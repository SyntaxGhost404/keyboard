package io.jora.keyboard;

import android.Manifest;
import android.content.*;
import android.graphics.*;
import android.inputmethodservice.InputMethodService;
import android.os.*;
import android.text.InputType;
import android.util.Size;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import android.widget.inline.InlinePresentationSpec;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/**
 * All editor mutations occur on the UI thread. A generation number and a snapshot of the
 * exact composing/context text follow each background request. No worker retains an editor.
 */
public final class JoraService extends InputMethodService implements Board.Host {
    private static final int CONTEXT=320;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService words=Executors.newSingleThreadExecutor(),
            proof=Executors.newSingleThreadExecutor(),auxiliary=Executors.newSingleThreadExecutor();
    private volatile int generation,session;
    private volatile boolean destroyed;
    private volatile Packs packs;
    private Packs.Session predictor;
    private Packs.Proofreader reader;
    private volatile Emoji emoji;
    private volatile Personal personal;
    private Config cfg;
    private Clips clips;
    private Voice voice;
    private Board board;
    private ImeFrame frame;
    private Field field;
    private boolean live,locked,upper,manualShift,composingOK=true;
    private int position=-1,selectionEnd=-1;
    private final ArrayDeque<Integer> expected=new ArrayDeque<>();
    private String before="",raw="",literal="",smartTail="",resultWord="";
    private long lastSpace,lastShift;
    private Suggest.Result result;
    private List<String> lastNext=Collections.emptyList();
    private List<Board.Choice> normal=Collections.emptyList();
    private List<String> glided=Collections.emptyList();
    private CompletionInfo[] completions;
    private Change change;
    private Rewrite rewrite;
    private int inlineTicket;
    private boolean pendingGlide;
    private final ArrayList<Runnable> deferred=new ArrayList<>();

    private static final class Change {
        final String from,to,context,kind;
        Change(String a,String b,String prefix,String cause){
            from=a;to=b;context=tail(prefix,36);kind=cause;
        }
    }
    private static final class Rewrite {
        final String sentence,suffix;
        final Grammar.Edit edit;
        Rewrite(String text,String ending,Grammar.Edit e){sentence=text;suffix=ending;edit=e;}
    }
    private static String tail(String s,int max){
        if(s.length()<=max)return s;
        int i=s.length()-max;
        if(Character.isLowSurrogate(s.charAt(i)))i++;
        return s.substring(i);
    }
    private static String last(String history){
        int n=history.lastIndexOf(' ');return history.substring(n+1);
    }
    private InputConnection ic(){return getCurrentInputConnection();}
    private void later(Runnable r){if(!destroyed)main.post(()->{if(!destroyed)r.run();});}
    @Override public void onCreate(){
        super.onCreate();
        cfg=new Config(this);personal=new Personal(cfg);
        clips=new Clips(cfg,()->{if(live&&board!=null&&!board.noData)board.clipsChanged();});
        voice=new Voice(this,new Voice.Sink(){
            @Override public void state(String message){if(live&&board!=null)board.setVoice(message);}
            @Override public void finish(String text,String error){
                if(!live||board==null)return;
                board.closePanel();
                if(!text.isEmpty()&&!board.noData)insert(upper?Writing.title(text):text);
                if(!error.isEmpty())board.toast(error);
            }
        });
        words.execute(()->{
            packs=Packs.get(this);
            later(()->{if(live&&board!=null)update();});
        });
        auxiliary.execute(()->{
            emoji=new Emoji(cfg);
            later(()->{if(board!=null)board.setEmoji(emoji);});
        });
    }
    @Override public View onCreateInputView(){
        if(board!=null)board.clearSession();
        board=new Board(this,cfg,clips,this);
        if(emoji!=null)board.setEmoji(emoji);
        frame=new ImeFrame(this,board,Board.palette(cfg)[0]);
        return frame;
    }
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public void onStartInput(EditorInfo info,boolean restarting){
        super.onStartInput(info,restarting);
        invalidateSession();
        field=new Field(info,cfg);position=info.initialSelStart;selectionEnd=info.initialSelEnd;
        if(board!=null)board.clearSession();
    }
    @Override public void onStartInputView(EditorInfo info,boolean restarting){
        super.onStartInputView(info,restarting);
        if(board==null)return;
        field=new Field(info,cfg);
        live=true;board.clearSession();field.show(board,cfg);tintNavigation();
        position=info.initialSelStart;selectionEnd=info.initialSelEnd;
        if(field.personal&&cfg.contacts()){
            personal.observe();auxiliary.execute(personal::refreshContacts);
        }else personal.close();
        clips.start(field.personal);
        if(board.discordAllowed())DiscordLibrary.get(this).refresh(false);
        reload();update();
    }
    @Override public void onWindowShown(){super.onWindowShown();tintNavigation();}
    @Override public void surfaceChanged(){
        if(board==null)return;
        int color=board.surfaceColor();
        if(frame!=null)frame.setBackgroundColor(color);
        if(getWindow()!=null&&getWindow().getWindow()!=null)getWindow().getWindow().setNavigationBarColor(color);
    }
    private void tintNavigation(){
        if(getWindow()==null||getWindow().getWindow()==null)return;
        Window w=getWindow().getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        surfaceChanged();
        if(frame!=null)frame.requestApplyInsets();
        if(Build.VERSION.SDK_INT>=29)w.setNavigationBarContrastEnforced(false);
        if(Build.VERSION.SDK_INT>=30){
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController controller=w.getInsetsController();
            int light=WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if(controller!=null)controller.setSystemBarsAppearance(cfg.dark()?0:light,light);
        }else{
            int flags=w.getDecorView().getSystemUiVisibility(),light=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            w.getDecorView().setSystemUiVisibility(cfg.dark()?flags&~light:flags|light);
        }
    }
    private void invalidateSession(){
        generation++;session++;inlineTicket++;live=false;
        main.removeCallbacks(grammarStart);
        pendingGlide=false;deferred.clear();expected.clear();
        raw=before=literal=smartTail=resultWord="";change=null;result=null;rewrite=null;completions=null;
        normal=Collections.emptyList();lastNext=glided=Collections.emptyList();
        locked=upper=manualShift=false;composingOK=true;lastSpace=lastShift=0;
        if(voice!=null)voice.cancel();
        if(clips!=null)clips.stop();
        if(personal!=null)personal.close();
        clearContext();
    }
    @Override public void onFinishInputView(boolean finishingInput){
        if(!raw.isEmpty()&&ic()!=null)ic().finishComposingText();
        invalidateSession();if(board!=null)board.clearSession();
        super.onFinishInputView(finishingInput);
    }
    @Override public void onFinishInput(){
        invalidateSession();field=null;
        if(board!=null)board.clearSession();
        super.onFinishInput();
    }
    @Override public void onDestroy(){
        invalidateSession();destroyed=true;
        if(board!=null)board.clearSession();
        contextWorker.execute(()->{if(predictor!=null)predictor.close();});
        proof.execute(()->{if(reader!=null)reader.close();});
        contextWorker.shutdown();words.shutdown();proof.shutdown();auxiliary.shutdownNow();
        main.removeCallbacksAndMessages(null);super.onDestroy();
    }
    @Override public void onTrimMemory(int level){
        super.onTrimMemory(level);
        if(!live&&!destroyed&&level>=TRIM_MEMORY_UI_HIDDEN){
            proof.execute(()->{if(reader!=null){reader.close();reader=null;}});
            contextWorker.execute(()->{if(predictor!=null){predictor.close();predictor=new Packs.Session(packs);}});
        }
    }
    @Override protected void onCurrentInputMethodSubtypeChanged(InputMethodSubtype subtype){
        super.onCurrentInputMethodSubtypeChanged(subtype);
        if(subtype==null||cfg==null)return;
        String tag=subtype.getLanguageTag();
        if(tag.startsWith("en")||tag.startsWith("bn")){
            boolean bangla=tag.startsWith("bn");
            if(live&&board!=null&&field!=null){if(bangla!=board.bn)switchLanguage(bangla);}
            else if(!cfg.prefs.contains("bn"))cfg.set("bn",bangla);
        }
    }
    @Override public boolean onKeyDown(int keyCode,KeyEvent event){
        if(keyCode==KeyEvent.KEYCODE_BACK&&event.getRepeatCount()==0&&board!=null&&live&&board.goBack())return true;
        return super.onKeyDown(keyCode,event);
    }
    private String read(int count){
        if(field==null||field.secret||field.raw||ic()==null)return "";
        CharSequence value=ic().getTextBeforeCursor(count,0);
        return value==null?"":value.toString();
    }
    private void reload(){
        before=read(field.privateMode?48:CONTEXT);
        raw=literal=smartTail="";glided=Collections.emptyList();change=null;manualShift=false;expected.clear();
        result=null;lastSpace=0;
    }
    private void record(int delta){
        if(position>=0){
            int start=selectionEnd>=0?Math.min(position,selectionEnd):position;
            selectionEnd=position=Math.max(0,start+delta);
            if(expected.size()>=18)expected.removeFirst();
            expected.addLast(position);
        }
    }
    @Override public void onUpdateSelection(int oldStart,int oldEnd,int start,int end,int composingStart,int composingEnd){
        super.onUpdateSelection(oldStart,oldEnd,start,end,composingStart,composingEnd);
        if(!live||board==null||field==null)return;
        if(start==end&&expected.contains(start)){
            while(!expected.isEmpty()&&expected.removeFirst()!=start){}
            return;
        }
        if(start==position&&end==selectionEnd)return;
        if(start==end&&end==composingEnd&&composingStart>=0&&!raw.isEmpty()&&composingEnd-composingStart==raw.length()){
            position=selectionEnd=end;return;
        }
        position=start;selectionEnd=end;
        if(!raw.isEmpty()&&ic()!=null)ic().finishComposingText();
        pendingGlide=false;deferred.clear();generation++;
        reload();update();
    }
    private void syncCaps(){
        boolean cap=field.capsChars||field.capsWords&&raw.isEmpty()&&(before.isEmpty()||!Writing.wordChar(before.charAt(before.length()-1)));
        if(!manualShift)upper=locked||!board.bn&&field.standard&&cfg.yes("caps")&&
                (cap||raw.isEmpty()&&Writing.capStart(before));
        board.upper=upper;board.locked=locked;board.prefix=raw.isEmpty()?tail(before,5):raw;
    }
    private boolean personal(){return field.personal&&!Writing.looksTechnical(before);}
    private boolean canAuto(){
        return field.autocorrect&&cfg.yes("auto")&&!raw.isEmpty()&&!raw.equals(literal)&&!Writing.looksTechnical(before);
    }
    private void switchLanguage(boolean bn){
        if(field.forceAscii){board.toast("This field requires English");return;}
        seal();generation++;cfg.set("bn",bn);board.bn=bn;
        locked=upper=manualShift=false;smartTail="";change=null;lastNext=Collections.emptyList();
        board.setChoices(Collections.emptyList(),false);clearContext();board.backToLetters();update();
    }


    private final ExecutorService contextWorker=Executors.newSingleThreadExecutor();
    private String contextKey="";
    private volatile int contextRevision;
    private boolean nextReady;
    private void requestContext(String history,boolean bn){
        if(packs==null||!cfg.yes("next")){lastNext=Collections.emptyList();return;}
        String id=(bn?"bd ":"uk ")+history;
        if(id.equals(contextKey))return;
        final int ticket=++contextRevision;
        contextKey=id;lastNext=Collections.emptyList();nextReady=false;
        contextWorker.execute(()->{
            if(ticket!=contextRevision||destroyed)return;
            if(predictor==null)predictor=new Packs.Session(packs);
            List<String> next=predictor.next(history,bn,()->ticket!=contextRevision||destroyed);
            later(()->{
                if(ticket!=contextRevision||!live||board==null)return;
                nextReady=true;lastNext=next;
                if(raw.isEmpty()&&!pendingGlide)predictEmpty();
                // A prefix already sent to the word worker owns its result. The next keypress
                // can use this new context without a second rerank of the same prefix.
            });
        });
    }
    private void clearContext(){
        contextRevision++;contextKey="";nextReady=false;lastNext=Collections.emptyList();
        if(!destroyed)contextWorker.execute(()->{if(predictor!=null)predictor.clear();});
    }
    private void update(){
        if(!live||board==null||field==null)return;
        int id=++generation;
        main.removeCallbacks(grammarStart);
        result=null;resultWord="";rewrite=null;
        syncCaps();
        normal=Collections.emptyList();
        if(!field.compose||!composingOK||position!=selectionEnd||pendingGlide){
            board.setChoices(normal,false);return;
        }
        if(slotForRestore()){
            board.setChoices(Collections.singletonList(new Board.Choice("↶  Restore","restore","")),false);return;
        }
        final String history=Writing.history(before);
        if(!glided.isEmpty()){
            ArrayList<Board.Choice> list=new ArrayList<>();
            for(String text:glided)list.add(new Board.Choice(text,"repick"));
            normal=list;showChoices();return;
        }
        if(raw.isEmpty()){
            if(!before.trim().isEmpty()&&!Writing.looksTechnical(before)){
                if(cfg.yes("grammar"))main.postDelayed(grammarStart,225);
                if(cfg.yes("next")&&packs!=null){
                    board.beginPrediction("");
                    requestContext(history,board.bn);
                    if(nextReady)predictEmpty();
                }else showChoices();
            }else showChoices();
            return;
        }
        if(!Writing.looksTechnical(before))requestContext(history,board.bn);
        boolean show=cfg.yes("words")||cfg.yes("spell");
        if(show&&packs!=null)board.beginPrediction(raw);
        else{
            if(show)normal=Collections.singletonList(new Board.Choice(raw,"raw"));
            showChoices();
        }
        predictWord(id);
    }
    private boolean slotForRestore(){
        return change!=null&&(change.kind.equals("scrub")||change.kind.equals("grammar"));
    }
    private void predictWord(int id){
        if(packs==null||raw.isEmpty()||!cfg.yes("words")&&!cfg.yes("spell")&&!canAuto())return;
        String input=raw,previous=before;
        boolean bd=Writing.bangla(input),use=personal();
        List<String> predicted=lastNext;
        final boolean allow=canAuto();
        BooleanSupplier stale=()->generation!=id||destroyed;
        words.execute(()->{
            if(stale.getAsBoolean())return;
            String history=Writing.history(previous);
            List<String> extra=use?personal.hints(input,last(history),bd):Collections.emptyList();
            boolean protect=use&&personal.protects(input);
            if(stale.getAsBoolean())return;
            Suggest.Result got=packs.engine(bd).lookup(input,Writing.context(previous),predicted,extra,protect,false,stale);
            if(stale.getAsBoolean())return;
            String proposed=got.correction;
            boolean approved=allow&&proposed!=null&&(!use||!personal.forbidden(input,proposed)&&!personal.hidden(proposed));
            ArrayList<Board.Choice> list=new ArrayList<>();
            if(cfg.yes("words")||cfg.yes("spell")){
                list.add(new Board.Choice(input,"raw"));
                if(cfg.yes("words")||cfg.yes("spell")&&got.misspelled){
                    if(approved)list.add(new Board.Choice(proposed,"correct"));
                    String glyph=cfg.yes("emoji")?Emoji.forWord(input):null;
                    for(String s:got.words){
                        if(list.size()>=8)break;
                        if(Writing.key(s).equals(Writing.key(input))||approved&&proposed.equals(s)||use&&personal.hidden(s))continue;
                        list.add(new Board.Choice(s,"word"));
                    }
                    if(glyph!=null)list.add(Math.min(2,list.size()),new Board.Choice(glyph,"replaceEmoji"));
                }
            }
            later(()->{
                if(stale.getAsBoolean()||!raw.equals(input)||!live)return;
                result=got;resultWord=input;normal=list;showChoices();
            });
        });
    }
    private void predictEmpty(){
        if(!live||!raw.isEmpty()||board==null||!field.compose||position!=selectionEnd||slotForRestore())return;
        if(!cfg.yes("next")||before.trim().isEmpty()||Writing.looksTechnical(before)){
            normal=Collections.emptyList();showChoices();return;
        }
        String history=Writing.history(before);
        String prev=last(history);
        boolean cap=!board.bn&&upper,bd=board.bn,use=personal();
        int id=generation;
        List<String> predicted=lastNext;
        words.execute(()->{
            if(id!=generation)return;
            LinkedHashSet<String> candidates=new LinkedHashSet<>();
            if(use)candidates.addAll(personal.hints("",prev,bd));
            candidates.addAll(predicted);
            ArrayList<Board.Choice> list=new ArrayList<>();
            String glyph=cfg.yes("emoji")?Emoji.forWord(prev):null;
            for(String s:candidates){
                if(s.isEmpty()||use&&personal.hidden(s))continue;
                if(!bd&&Writing.bangla(s))continue;
                list.add(new Board.Choice(cap?Writing.title(s):s,"predict"));
                if(list.size()>=8)break;
            }
            if(glyph!=null)list.add(Math.min(2,list.size()),new Board.Choice(glyph,"glyph"));
            later(()->{
                if(id!=generation||!raw.isEmpty()||!live||slotForRestore())return;
                normal=list;showChoices();
            });
        });
    }
    private void showChoices(){
        if(board==null||!live)return;
        ArrayList<Board.Choice> list=new ArrayList<>(normal);
        if(rewrite!=null){
            String text=rewrite.edit.replacement;
            list.add(0,new Board.Choice("✓ "+(text.isEmpty()?"Remove":text),"proof",""));
        }
        board.finishPrediction(list,cfg.yes("spell")&&result!=null&&result.misspelled);
    }
    private final Runnable grammarStart=()->{
        if(!live||field==null||!field.compose||!raw.isEmpty()||!cfg.yes("grammar")||packs==null)return;
        String source=before;
        String sentence=Writing.sentence(source);
        if(sentence.length()<4||sentence.length()>200||sentence.indexOf(' ')<0)return;
        int end=source.lastIndexOf(sentence)+sentence.length();
        if(end<sentence.length())return;
        String suffix=source.substring(end);
        if(!suffix.trim().isEmpty())return;
        int id=generation;
        boolean neural=cfg.yes("checkNeural");
        BooleanSupplier stopped=()->generation!=id||destroyed;
        proof.execute(()->{
            if(stopped.getAsBoolean())return;
            if(reader==null)reader=new Packs.Proofreader(packs);
            Grammar.Edit edit=neural?reader.review(sentence,stopped):Grammar.inspect(sentence,Writing.bangla(sentence));
            if(edit==null||stopped.getAsBoolean())return;
            later(()->{
                if(id==generation&&live&&before.equals(source)){
                    rewrite=new Rewrite(sentence,suffix,edit);showChoices();
                }
            });
        });
    };


    private void appendBefore(String text){
        if(field.secret||field.raw){before="";return;}
        before=tail(before+tail(text,CONTEXT),field.privateMode?48:CONTEXT);
    }
    private void seal(){
        if(!raw.isEmpty()){
            if(ic()!=null)ic().finishComposingText();
            appendBefore(raw);
        }
        raw=literal="";result=null;glided=Collections.emptyList();
    }
    private void compose(String text){
        InputConnection conn=ic();if(conn==null)return;
        int old=raw.length();
        if(conn.setComposingText(text,1)){
            record(text.length()-old);raw=text;
            if(text.isEmpty())conn.finishComposingText();
        }else{
            composingOK=false;
            String extra=text.startsWith(raw)?text.substring(old):"";
            seal();
            if(!extra.isEmpty())commit(extra);
        }
    }
    /** Commit a replacement for the current composing region (or insert at the selection). */
    private void commit(String text){
        InputConnection conn=ic();if(conn==null)return;
        if(field.raw&&text.length()==1&&text.charAt(0)<128){
            sendKeyChar(text.charAt(0));raw="";return;
        }
        boolean sent=conn.commitText(text,1);
        if(!sent){
            if(text.length()==1&&text.charAt(0)<128)sendKeyChar(text.charAt(0));
            composingOK=false;
        }
        record(text.length()-raw.length());
        appendBefore(text);
        raw=literal="";manualShift=false;result=null;glided=Collections.emptyList();
    }
    private boolean erase(int n){
        if(n<=0||ic()==null)return false;
        if(!ic().deleteSurroundingText(n,0))return false;
        before=n<=before.length()?before.substring(0,before.length()-n):"";
        record(-n);return true;
    }
    private void insert(String s){
        if(s==null||s.isEmpty()||ic()==null)return;
        seal();change=null;smartTail="";lastSpace=0;
        commit(s);update();
    }
    private boolean matches(String suffix){
        return suffix!=null&&!suffix.isEmpty()&&position==selectionEnd&&read(suffix.length()+2).endsWith(suffix);
    }
    private void learn(String history,String word){
        if(!field.personal||!cfg.yes("learn")||Writing.looksTechnical(history)||!Writing.simpleWord(word))return;
        String prev=last(Writing.history(history));
        auxiliary.execute(()->personal.learn(prev,word));
    }
    private String fix(){
        if(!canAuto())return null;
        if(field.personal&&personal.protects(raw))return null;
        String guess;
        if(raw.equals("i")&&cfg.yes("caps"))guess="I";
        else if(result!=null&&raw.equals(resultWord))guess=result.correction;
        else {
            guess=Suggest.safeFix(raw);
            // A bounded search also handles the case where space wins the race with the UI.
            if(guess==null&&packs!=null&&raw.length()>=4&&raw.length()<=24){
                long end=System.nanoTime()+4_000_000L;
                Suggest.Result fast=packs.engine(Writing.bangla(raw)).lookup(raw,Writing.context(before),
                        lastNext,Collections.emptyList(),false,true,()->System.nanoTime()>end);
                if(System.nanoTime()<=end)guess=fast.correction;
            }
        }
        if(guess==null||raw.equals(guess)||field.personal&&(personal.forbidden(raw,guess)||personal.hidden(guess)))return null;
        return guess;
    }
    private void type(String piece){
        if(piece==null||piece.isEmpty())return;
        if(cfg.yes("normalise")&&Writing.bangla(piece))piece=Normalizer.normalize(piece,Normalizer.Form.NFC);
        boolean word=true;
        for(int i=0;i<piece.length();i++)if(!Writing.wordChar(piece.charAt(i))){word=false;break;}
        if(!word||raw.isEmpty()&&(piece.equals("'")||piece.equals("’")||piece.equals("-"))){
            separator(piece);return;
        }
        if(!glided.isEmpty()){
            String accepted=raw;String history=before;seal();learn(history,accepted);
            if(cfg.yes("smartSpace"))commit(" ");
        }
        lastSpace=0;change=null;smartTail="";literal="";manualShift=false;
        if(field.compose&&composingOK&&!Writing.looksTechnical(before)
                &&(raw.length()>0||before.isEmpty()||!Writing.wordChar(before.charAt(before.length()-1)))
                &&(raw.isEmpty()||Writing.bangla(raw)==Writing.bangla(piece))&&raw.length()+piece.length()<=56){
            compose(raw+piece);
        }else{
            seal();commit(piece);
        }
        update();
    }
    private void separator(String join){
        InputConnection conn=ic();if(conn==null)return;
        long time=SystemClock.uptimeMillis();
        boolean space=join.equals(" ");
        boolean punctuation=join.length()==1&&".,?!;:।…)]}।%".contains(join);
        boolean fullStop=space&&field.standard&&!field.privateMode&&cfg.yes("period")&&raw.isEmpty()&&
                time-lastSpace<760&&lastSpace>0&&before.length()>=2&&before.endsWith(" ")&&!Writing.looksTechnical(before.trim());
        conn.beginBatchEdit();
        try{
            if(fullStop){
                int prev=before.codePointBefore(before.length()-1);
                if((Character.isLetterOrDigit(prev)||Writing.mark(prev)||")]}\"'".indexOf(prev)>=0)
                        &&matches(tail(before,8))&&erase(1)){
                    String stop=board.bn?"। ":". ";
                    change=new Change(" ",stop,before,"period");commit(stop);
                    smartTail="";lastSpace=0;board.afterSeparator();update();return;
                }
            }
            if(punctuation&&raw.isEmpty()&&!smartTail.isEmpty()&&before.endsWith(" ")&&matches(smartTail))erase(1);
            smartTail="";
            String original=raw,history=before;
            boolean canFix=space||punctuation||join.equals("\n");
            String correction=canFix&&glided.isEmpty()?fix():null;
            String output=correction==null?original:correction;
            if(correction!=null&&cfg.yes("undo"))change=new Change(original,output+join,history,"fix");
            else change=null;
            commit(output+join);
            if(canFix&&!output.isEmpty())learn(history,output);
            lastSpace=space?time:0;
            if(space||Writing.end(join.charAt(0)))board.afterSeparator();
        }finally{conn.endBatchEdit();}
        update();
    }
    private void accept(String selected,String action){
        if(selected.isEmpty())return;
        boolean asTyped=action.equals("raw");
        boolean next=action.equals("predict");
        String original=raw,history=before;
        if(!next&&original.isEmpty()&&!"repick".equals(action))return;
        if("repick".equals(action)){
            compose(selected);manualShift=false;update();return;
        }
        String prefix=next&&!before.isEmpty()&&Writing.wordChar(before.charAt(before.length()-1))?" ":"";
        String space=cfg.yes("smartSpace")&&!action.equals("replaceEmoji")?" ":"";
        String pick=prefix+selected+space;
        if(!asTyped&&!original.isEmpty()&&!selected.equals(original)&&cfg.yes("undo"))
            change=new Change(original,pick,before,"pick");
        else change=null;
        commit(pick);smartTail=space.isEmpty()?"":tail(before,32);
        lastSpace=SystemClock.uptimeMillis();
        if(!action.equals("replaceEmoji"))learn(history,selected);
        board.afterSeparator();update();
    }
    private boolean restore(boolean explicit){
        Change c=change;
        if(c==null||!raw.isEmpty()||c.kind.equals("scrub")&&!explicit)return false;
        String expected=c.context+c.to;
        if(!expected.isEmpty()&&!matches(expected))return false;
        if(expected.isEmpty()&&!read(2).isEmpty())return false;
        change=null;smartTail="";lastSpace=0;
        InputConnection conn=ic();if(conn==null)return false;
        conn.beginBatchEdit();
        try{
            if(!c.to.isEmpty()&&!erase(c.to.length()))return false;
            if(c.kind.equals("fix")||c.kind.equals("pick")){
                compose(c.from);literal=c.from;
                if(c.kind.equals("fix")&&field.personal&&cfg.yes("learn"))personal.forbid(c.from,c.to.trim());
            }else commit(c.from);
        }finally{conn.endBatchEdit();}
        update();return true;
    }
    private void backspace(){
        InputConnection conn=ic();if(conn==null)return;
        lastSpace=0;smartTail="";manualShift=false;
        if(restore(false))return;
        change=null;
        if(!raw.isEmpty()){
            if(!glided.isEmpty()){
                compose("");glided=Collections.emptyList();
            }else compose(raw.substring(0,raw.length()-Writing.deleteUnits(raw)));
        }else if(position!=selectionEnd&&position>=0){
            commit("");
        }else if(field.secret||field.raw){
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);record(-1);
        }else{
            if(before.isEmpty())before=read(CONTEXT);
            int units=Writing.deleteUnits(before);
            if(units==0||!erase(units))sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        }
        update();
    }
    private void deleteWords(int count){
        if(field.secret||field.raw||position!=selectionEnd)return;
        seal();String original=read(CONTEXT);before=original;
        String keep=original;
        for(int i=0;i<count&&!keep.isEmpty();i++)keep=keep.substring(0,keep.length()-Writing.previousWordUnits(keep));
        int units=original.length()-keep.length();
        if(units>0&&erase(units)){
            change=new Change(original.substring(keep.length()),"",keep,"scrub");
            smartTail="";lastSpace=0;
        }
        update();
    }
    private void applyProof(){
        Rewrite r=rewrite;InputConnection conn=ic();
        if(r==null||conn==null||!raw.isEmpty())return;
        String old=r.sentence+r.suffix,adjusted=r.edit.apply(r.sentence)+r.suffix;
        if(!matches(old)){reload();update();return;}
        conn.beginBatchEdit();
        try{
            if(!erase(old.length()))return;
            change=new Change(old,adjusted,before,"grammar");
            commit(adjusted);smartTail="";
        }finally{conn.endBatchEdit();}
        update();
    }


    @Override public void glide(Glide.Trace path){
        if(!live||field==null||!field.compose||ic()==null||board==null)return;
        if(pendingGlide){deferred.add(()->glide(path));return;}
        final boolean bd=board.bn,cap=upper,allCaps=locked;
        List<String> context=lastNext;
        int id=++generation;pendingGlide=true;
        board.beginPrediction("");
        words.execute(()->{
            if(id!=generation)return;
            List<String> hits=Glide.decode(path,packs.engine(bd),context,()->generation!=id||destroyed);
            later(()->{
                if(id!=generation||!live||ic()==null)return;
                pendingGlide=false;
                if(!hits.isEmpty()){
                    String old=raw,previous=before;
                    seal();
                    if(!old.isEmpty())learn(previous,old);
                    if(!before.isEmpty()&&cfg.yes("smartSpace")){
                        int end=before.codePointBefore(before.length());
                        if(Writing.wordChar(end)||".,?!।".indexOf(end)>=0)commit(" ");
                    }
                    ArrayList<String> forms=new ArrayList<>();
                    for(String w:hits)forms.add(allCaps?w.toUpperCase(Writing.UK):cap?Writing.title(w):w);
                    change=null;smartTail="";lastSpace=0;manualShift=false;
                    compose(forms.get(0));glided=forms;
                }else board.toast("Try a longer glide");
                update();
                ArrayList<Runnable> todo=new ArrayList<>(deferred);deferred.clear();
                for(Runnable act:todo)act.run();
            });
        });
    }
    private void shift(boolean lock){
        long t=SystemClock.uptimeMillis();
        if(lock){locked=!locked;upper=locked;}
        else if(lastShift!=0&&t-lastShift<370){locked=true;upper=true;}
        else{upper=!upper;locked=false;}
        lastShift=t;manualShift=true;syncCaps();board.refresh();
    }
    private void enter(boolean line){
        if(ic()==null)return;
        if(line||field.actionLabel.isEmpty()&&(field.actionId==EditorInfo.IME_ACTION_NONE||
                field.actionId==EditorInfo.IME_ACTION_UNSPECIFIED)){
            if(field.multi||line&&field.standard)separator("\n");
            else{seal();sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);reload();update();}
        }else{
            seal();change=null;
            if(!ic().performEditorAction(field.actionId))sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        }
    }
    private void moveCursor(int steps){
        if(steps==0||ic()==null)return;
        seal();
        int count=Math.min(25,Math.abs(steps));
        if(selectionEnd>=0&&!field.secret&&!field.raw){
            boolean left=steps<0;
            CharSequence text=left?ic().getTextBeforeCursor(100,0):ic().getTextAfterCursor(100,0);
            if(text!=null){
                String s=text.toString();int n=left?s.length():0;
                for(int i=0;i<count;i++){
                    if(left){if(n==0)break;n-=Writing.deleteUnits(s.substring(0,n));}
                    else {
                        if(n>=s.length())break;
                        n+=Character.charCount(s.codePointAt(n));
                        while(n<s.length()&&!Writing.bengali(s.charAt(n))&&Writing.mark(s.codePointAt(n))){
                            int cp=s.codePointAt(n);n+=Character.charCount(cp);
                            if(cp==0x200d&&n<s.length())n+=Character.charCount(s.codePointAt(n));
                        }
                    }
                }
                int target=left?Math.max(0,Math.min(position,selectionEnd)-(s.length()-n)):
                        Math.max(position,selectionEnd)+n;
                int anchor=board.selection?position:target;
                if(ic().setSelection(anchor,target)){
                    position=anchor;selectionEnd=target;reload();update();return;
                }
            }
        }
        for(int i=0;i<count;i++)motion(steps<0?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT);
    }
    private void motion(int code){
        seal();change=null;generation++;
        if(board.selection){
            long t=SystemClock.uptimeMillis();
            int shift=KeyEvent.META_SHIFT_ON|KeyEvent.META_SHIFT_LEFT_ON;
            for(int op=0;op<2;op++)ic().sendKeyEvent(new KeyEvent(t,t,op,code,0,shift,
                    KeyCharacterMap.VIRTUAL_KEYBOARD,0,KeyEvent.FLAG_SOFT_KEYBOARD,InputDevice.SOURCE_KEYBOARD));
        }else sendDownUpKeyEvents(code);
    }
    private void edit(int id){
        seal();change=null;lastSpace=0;
        if(ic()!=null){
            boolean ok=ic().performContextMenuAction(id);
            if(!ok&&id==android.R.id.paste)insert(clips.read(true));
        }
        board.selection=false;reload();update();
    }
    private void voice(){
        if(!field.personal)return;
        if(!cfg.granted(Manifest.permission.RECORD_AUDIO)){
            seal();Config.launch(this,"voice");return;
        }
        seal();voice.start(board.bn,cfg.yes("offlineVoice"));
    }
    private boolean discordEditor(){
        EditorInfo info=getCurrentInputEditorInfo();
        return live&&!destroyed&&board!=null&&board.discordAllowed()&&board.panel().equals("discord")
                &&field!=null&&field.discordText&&info!=null&&DiscordApi.PACKAGE.equals(info.packageName)
                &&new Field(info,cfg).discordText&&ic()!=null;
    }
    @Override public boolean insertDiscord(DiscordApi.Face face){
        if(pendingGlide||!discordEditor())return false;
        InputConnection target=ic();int ticket=session;
        try{
            seal();change=null;smartTail="";lastSpace=0;
            if(ticket!=session||target!=ic()||!discordEditor())return false;
            // Consecutive taps must remain separately clickable. A single link has no trailing space.
            String link=DiscordApi.endsInLink(before)?" "+face.link():face.link();
            boolean success=target.commitText(link,1);
            if(ticket==session&&live){reload();update();}
            return success;
        }catch(RuntimeException rejected){return false;}
    }
    private boolean canUseMedia(){
        return live&&!destroyed&&board!=null&&!board.noData&&field!=null&&field.personal&&
                cfg.yes("tenor")&&!cfg.yes("incognito")&&cfg.number("mode/"+field.app,0)!=2&&ic()!=null;
    }
    @Override public String reactionContext(){
        return canUseMedia()&&cfg.yes("mediaHints")?tail(before+raw,128):"";
    }
    @Override public String[] mediaTypes(){
        EditorInfo info=getCurrentInputEditorInfo();
        return canUseMedia()&&info!=null&&info.contentMimeTypes!=null?info.contentMimeTypes.clone():new String[0];
    }
    @Override public boolean insertMedia(TenorPage.Result item,TenorImages.Attachment file){
        if(!canUseMedia()||pendingGlide||!item.valid()||
                !board.panel().equals(item.sticker?"stickers":"gif"))return false;
        InputConnection target=ic();int token=session;
        if(file!=null&&!TenorImages.accepts(mediaTypes(),file.mime))return false;
        try{
            seal();change=null;smartTail="";lastSpace=0;
            if(target!=ic()||token!=session||!canUseMedia())return false;
            boolean inserted;
            if(file==null){
                // Link insertion is a separate, labelled action. Never change format silently.
                inserted=target.commitText(item.link,1);
            }else{
                String label=item.description.isEmpty()?(item.sticker?"Tenor sticker":"Tenor GIF"):item.description;
                ClipDescription description=new ClipDescription(label,new String[]{file.mime});
                InputContentInfo media=new InputContentInfo(file.uri,description,android.net.Uri.parse(item.link));
                inserted=target.commitContent(media,InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,null);
            }
            if(token==session&&live){reload();update();}
            return inserted;
        }catch(RuntimeException rejected){return false;}
    }
    @Override public void press(String cmd,String arg){
        if(!live||board==null||field==null||ic()==null)return;
        if(pendingGlide){
            if(deferred.size()<48)deferred.add(()->press(cmd,arg));
            return;
        }
        if(!cmd.equals("shift"))lastShift=0;
        switch(cmd){
            case "type":type(arg);break;
            case "space":separator(" ");break;
            case "shift":shift(false);break;
            case "capsLock":shift(true);break;
            case "del":backspace();break;
            case "enter":enter(false);break;
            case "line":enter(true);break;
            case "lang":switchLanguage(!board.bn);break;
            case "chooseLang":switchLanguage(arg.equals("bn"));break;
            case "picker":getSystemService(InputMethodManager.class).showInputMethodPicker();break;
            case "glyph":case "pasteText":insert(arg);break;
            case "raw":case "correct":case "word":case "predict":case "repick":case "replaceEmoji":accept(arg,cmd);break;
            case "proof":applyProof();break;
            case "explain":if(rewrite!=null)board.toast(rewrite.edit.reason);break;
            case "scrub":deleteWords(Integer.parseInt(arg));break;
            case "restore":restore(true);break;
            case "cursor":moveCursor(Integer.parseInt(arg));break;
            case "teach":
                if(field.personal&&Writing.simpleWord(arg)){personal.save(arg,"");literal=arg;update();board.toast("Added to dictionary");}break;
            case "forget":
                if(field.personal){
                    if(!raw.isEmpty())personal.forbid(raw,arg);
                    personal.forget(arg);update();board.toast("Suggestion hidden");
                }break;
            case "colour":tintNavigation();break;
            case "settings":seal();Config.launch(this,"home");break;
            case "mic":voice();break;
            case "stopVoice":voice.cancel();board.closePanel();break;
            case "undo":if(!restore(true))edit(android.R.id.undo);break;
            case "redo":edit(android.R.id.redo);break;
            case "copy":edit(android.R.id.copy);break;
            case "cut":edit(android.R.id.cut);break;
            case "paste":edit(android.R.id.paste);break;
            case "selectAll":edit(android.R.id.selectAll);break;
            case "select":board.selection=!board.selection;board.refresh();break;
            case "left":motion(KeyEvent.KEYCODE_DPAD_LEFT);break;
            case "right":motion(KeyEvent.KEYCODE_DPAD_RIGHT);break;
            case "up":motion(KeyEvent.KEYCODE_DPAD_UP);break;
            case "down":motion(KeyEvent.KEYCODE_DPAD_DOWN);break;
            case "start":motion(KeyEvent.KEYCODE_MOVE_HOME);break;
            case "end":motion(KeyEvent.KEYCODE_MOVE_END);break;
            case "enterTab":insert("\t");break;
            case "private":
                if(field.mode==2){board.closePanel();board.toast("Private for this app");return;}
                seal();cfg.set("incognito",!cfg.yes("incognito"));
                onStartInput(getCurrentInputEditorInfo(),true);onStartInputView(getCurrentInputEditorInfo(),true);
                board.toast(field.privateMode?"Private typing":"Private typing off");break;
            case "complete":
                int n=Integer.parseInt(arg);
                if(completions!=null&&n>=0&&n<completions.length&&completions[n]!=null){
                    ic().commitCompletion(completions[n]);completions=null;raw="";reload();update();
                }break;
        }
    }
    @Override public void onDisplayCompletions(CompletionInfo[] list){
        if(field==null||!live||field.privateMode||board==null||list==null)return;
        completions=list;
        ArrayList<Board.Choice> offered=new ArrayList<>();
        for(int i=0;i<list.length&&offered.size()<8;i++){
            if(list[i]!=null&&list[i].getText()!=null)offered.add(new Board.Choice(list[i].getText().toString(),"complete",""+i));
        }
        if(!offered.isEmpty()){generation++;board.setChoices(offered,false);}
    }
    @Override public InlineSuggestionsRequest onCreateInlineSuggestionsRequest(Bundle extras){
        if(Build.VERSION.SDK_INT<30||cfg==null||!cfg.yes("strip")||cfg.yes("incognito"))return null;
        int unit=Math.round(getResources().getDisplayMetrics().density*40);
        InlinePresentationSpec spec=new InlinePresentationSpec.Builder(new Size(unit,unit),new Size(unit*6,unit)).build();
        return new InlineSuggestionsRequest.Builder(Collections.singletonList(spec)).setMaxSuggestionCount(5).build();
    }
    @Override public boolean onInlineSuggestionsResponse(InlineSuggestionsResponse response){
        if(Build.VERSION.SDK_INT<30||board==null||field==null||!live)return false;
        int request=++inlineTicket;
        board.clearInline();
        if(field.mode==2||cfg.yes("incognito"))return false;
        List<InlineSuggestion> offers=response.getInlineSuggestions();
        if(offers==null||offers.isEmpty())return false;
        int h=Math.round(40*getResources().getDisplayMetrics().density);
        for(InlineSuggestion item:offers){
            item.inflate(this,new Size(ViewGroup.LayoutParams.WRAP_CONTENT,h),getMainExecutor(),view->{
                if(view==null||!live||request!=inlineTicket||board==null)return;
                board.inlineRow().addView(view,new LinearLayout.LayoutParams(-2,h));board.refresh();
            });
        }
        return true;
    }
}

