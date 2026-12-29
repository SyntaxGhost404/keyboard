package io.jora.keyboard;

import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.media.AudioManager;
import android.os.*;
import android.text.TextUtils;
import android.text.TextPaint;
import android.view.*;
import android.view.accessibility.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/** One input window. Key hit rectangles tile the board, independently of painted key insets. */
final class Board extends FrameLayout {
    interface Host {
        void press(String command,String value);
        void glide(Glide.Trace path);
        default void surfaceChanged(){}
        default boolean insertDiscord(DiscordApi.Face face){return false;}
        default String reactionContext(){return "";}
        default String[] mediaTypes(){return new String[0];}
        default boolean insertMedia(TenorPage.Result item,TenorImages.Attachment file){return false;}
    }
    static final class Choice {
        final String label,code,value;
        Choice(String text,String action){this(text,action,text);}
        Choice(String text,String action,String data){label=text;code=action;value=data;}
    }
    private static final int LETTER=0,FUNC=1,ENTER=2,SPACE=3,TOOL=4,ROUND=5,CHIP=6,OPTION=7,
            TEXT=8,CARD=9,FACE=10,HEAD=11,ACTIVE=12,PLAIN=13,SUB=14,DIGIT=15,HIGH=16;
    private static final int ABC=0,SYM=1,EXTRA=2;
    static final int TEXT_INPUT=0,NUMBER=1,PHONE=2,DATETIME=3;
    private static final String[] ALTS={"@","#","£","_","&","-","+","(",")","/","*","\"","'",":",";","!","?"};
    private static final int[][] COLOURS={
        // backdrop, keys, modifier, action, ink, secondary, active ink, accent, pressed
        {0xfff0f4f9,0xffffffff,0xffdfe3e7,0xffc2e7ff,0xff1f1f1f,0xff444746,0xff001d35,0xff0b57d0,0xffc9dbf4},
        {0xff202124,0xff37383b,0xff454746,0xffa8c7fa,0xffe3e3e3,0xffc4c7c5,0xff062e6f,0xffa8c7fa,0xff55575b},
        {0xfff0e9da,0xfffffcf4,0xffe4d8bf,0xfff5b967,0xff312d26,0xff60554a,0xff412300,0xff895300,0xffdcc6a3},
        {0xffd6ede9,0xfff8fffc,0xffbcdcd6,0xff8ad2c6,0xff122321,0xff385350,0xff003b35,0xff00665c,0xff9dccbe},
        {0xff000000,0xff2b2c2f,0xff3c4043,0xffa8c7fa,0xffe8eaed,0xffc4c7c5,0xff062e6f,0xffa8c7fa,0xff47494e}
    };
    static int[] palette(Config cfg){
        return paletteAt(cfg,cfg.number("theme",2));
    }
    static int[] paletteAt(Config cfg,int t){
        boolean dark=(cfg.app.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        return COLOURS[t>=3&&t<=5?t-1:t==2||t==0&&dark?1:0];
    }
    private static final class Key {
        final String action,value,label;
        String icon="",hint="",desc="";
        final RectF bounds;
        int kind;
        float size;
        boolean glide,selected,quiet;
        String[] alts;
        Key(String name,String data,String text,int style,float x,float y,float w,float h){
            action=name;value=data;label=text;kind=style;bounds=new RectF(x,y,x+w,y+h);
        }
        Key icon(String s){icon=s;return this;}
        Key hint(String s){hint=s;return this;}
        Key say(String s){desc=s;return this;}
        Key size(float s){size=s;return this;}
        Key alts(String... s){alts=s;return this;}
        Key selected(boolean s){selected=s;return this;}
        String description(){return !desc.isEmpty()?desc:!label.isEmpty()?label:action;}
    }
    private final Config cfg;
    private final Clips clips;
    private final Host host;
    private final float dp;
    private final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final Typeface medium=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final Ink ink=new Ink();
    private final KeyArt art;
    private final ArrayList<Key> keys=new ArrayList<>();
    private final Map<String,String[]> holds=new HashMap<>();
    private final RectF temp=new RectF();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final AudioManager audio;
    private final HorizontalScrollView inline;
    private final LinearLayout inlineRow;
    private final AccessibilityManager a11y;
    private final VirtualKeys nodes=new VirtualKeys();
    private int[] colour;
    private int layer,hand;
    private String panel="";
    private String search="",message="",voiceState="";
    private int swipeWords;
    private List<Choice> choices=Collections.emptyList();
    private int firstTool=-1;
    private boolean pending,paintedUpper,paintedLock,paintedMarks,paintedBn;
    private String pendingLiteral="";
    private final Runnable settleEmpty=()->{
        pending=false;pendingLiteral="";
        choices=Collections.emptyList();misspelled=false;
        if(panel.equals("candidates"))open("");else updateStrip();
    };
    private List<String> replies=Collections.emptyList();
    private ClipPanel clipboard;
    private TenorPanel media;
    private EmojiPanel picker;
    private DiscordPanel discord;
    private String discordTerm="";
    boolean discordApp,discordText;
    private String mediaTerm="";
    private final LocalTranslation translation;
    private String translated="";
    private boolean translating;
    private List<Emoji.Entry> faces=Collections.emptyList();
    private Emoji emoji;
    private float left,width,row,baseRow,top,barHeight,alphabet,usable,inset,numHeight,kw,gap;
    private boolean showDigits,strip,showTools,searchShift;
    private boolean compactRows;
    int input;
    boolean decimal,signed,forcedAscii,email,url,privateMode,secret,noData,glideable=true,selection;
    boolean bn,upper,locked,misspelled;
    String prefix="",action="enter",actionLabel="";
    boolean previewOnly;
    private static final String[] CARDS={"emoji","clip","edit","theme","gif","stickers","number","height","hand","private","reply","settings"};
    private static final String[] NAMES={"Emoji","Clipboard","Text editing","Theme","GIFs","Stickers","Number row","Resize","One-handed","Private","Replies","Settings"};

    Board(Context c,Config options,Clips clips,Host listener){
        super(c);art=new KeyArt(c);translation=new LocalTranslation(c);cfg=options;this.clips=clips;host=listener;previewOnly=listener==null;
        dp=c.getResources().getDisplayMetrics().density;
        audio=c.getSystemService(AudioManager.class);a11y=c.getSystemService(AccessibilityManager.class);
        setWillNotDraw(false);setClipChildren(false);setFocusable(false);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setImportantForAccessibility(previewOnly?IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS:IMPORTANT_FOR_ACCESSIBILITY_YES);
        inline=new HorizontalScrollView(c);
        inlineRow=new LinearLayout(c);inlineRow.setGravity(Gravity.CENTER_VERTICAL);
        inline.addView(inlineRow,new LayoutParams(-2,-1));
        inline.setHorizontalScrollBarEnabled(false);inline.setVisibility(GONE);
        addView(inline,new LayoutParams(1,1));
        try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getAssets().open("holds.tsv"),"UTF-8"))){
            String s;
            while((s=r.readLine())!=null){
                String[] f=s.split("\t");if(f.length==2)holds.put(f[0],f[1].split(","));
            }
        }catch(IOException e){android.util.Log.w("Jora","Long press data unavailable",e);}
        bn=cfg.bn();colour=palette(cfg);
    }
    LinearLayout inlineRow(){return inlineRow;}
    void clearInline(){inlineRow.removeAllViews();inline.setVisibility(GONE);refresh();}
    void setEmoji(Emoji data){
        emoji=data;
        if(picker!=null)picker.update(data);
        getFaces();refresh();
    }
    private void getFaces(){
        if(emoji!=null&&"find".equals(panel))faces=emoji.list(0,search,noData);
        else faces=Collections.emptyList();
    }
    void clipsChanged(){if(clipboard!=null&&!noData)clipboard.reload();}
    void clipFeedback(boolean hold){feedback(null,hold);}
    void pasteClip(String text){if(!noData&&clipboard!=null)send("pasteText",text);}
    private void closeClipboard(){
        if(clipboard!=null){removeView(clipboard);clipboard=null;}
    }
    /**
     * Draw the current literal immediately. Keep the two prediction cells painted while the
     * worker is running. Stale words are inert, including fingers already on the strip.
     */
    void beginPrediction(String literal){
        handler.removeCallbacks(settleEmpty);
        pending=true;pendingLiteral=literal;
        if(!literal.isEmpty()){
            ArrayList<Choice> buffer=new ArrayList<>(3);
            buffer.add(new Choice(literal,"raw"));
            for(int i=1;i<Math.min(3,choices.size());i++)buffer.add(choices.get(i));
            choices=buffer;misspelled=false;
        }
        updateStrip();
    }
    void finishPrediction(List<Choice> list,boolean typo){
        if(list.isEmpty()&&pending&&!choices.isEmpty()&&panel.isEmpty()){
            // Crossing a word boundary often produces an empty result followed by a new word
            // before the next gesture ends. Let the new word cancel the return to the toolbar.
            handler.removeCallbacks(settleEmpty);
            handler.postDelayed(settleEmpty,95);
        }else setChoices(list,typo);
    }
    void setChoices(List<Choice> list,boolean typo){
        handler.removeCallbacks(settleEmpty);
        pending=false;pendingLiteral="";
        choices=list;misspelled=typo;
        if(panel.equals("candidates")&&list.isEmpty()){open("");return;}
        updateStrip();
    }
    private boolean permitted(Key key){
        if(key.kind!=CHIP&&!(key.kind==OPTION&&panel.equals("candidates")))return true;
        if(pending)return key.action.equals("raw")&&key.value.equals(pendingLiteral);
        for(Choice item:choices)if(item.code.equals(key.action)&&item.value.equals(key.value))return true;
        return false;
    }
    private void updateStrip(){
        if(!panel.isEmpty()&&!panel.equals("candidates"))return;
        if(!panel.isEmpty()||firstTool<0||paintedUpper!=capitals()||paintedLock!=locked||
                paintedBn!=bengali()||paintedMarks!=(bengali()&&Writing.consonantEnd(prefix))){
            refresh();return;
        }
        if(!strip)return;
        // Only the header changes in the common case. Keep every letter, alternate and hit box.
        keys.subList(firstTool,keys.size()).clear();
        toolbar(inline.getVisibility()==VISIBLE);
        invalidate(0,0,getWidth(),(int)Math.ceil(top));
    }
    void clearSession(){
        stopTouch();
        cancelTranslation();
        pending=false;pendingLiteral="";firstTool=-1;
        choices=Collections.emptyList();replies=Collections.emptyList();closeClipboard();
        closeMedia();mediaTerm=discordTerm="";discordApp=discordText=false;
        faces=Collections.emptyList();inlineRow.removeAllViews();
        panel=search=message=voiceState=prefix="";layer=0;
        showTools=searchShift=misspelled=selection=false;
        handler.removeCallbacksAndMessages(null);resize();
    }
    void refresh(){
        if(getWidth()>0 && getHeight()>0)build(getWidth(),getHeight());
        invalidate();
    }
    void resize(){colour=palette(cfg);requestLayout();invalidate();}
    void setVoice(String s){
        voiceState=s;
        if(!"voice".equals(panel))open("voice");else refresh();
    }
    void toast(String text){
        message=text;
        handler.removeCallbacks(clearToast);handler.postDelayed(clearToast,1900);refresh();
    }
    private final Runnable clearToast=()->{message="";refresh();};
    void closePanel(){open("");}
    boolean goBack(){
        if(clipboard!=null&&clipboard.back())return true;
        if(media!=null&&media.back())return true;
        if(picker!=null&&picker.back())return true;
        if(discord!=null&&!discordTerm.isEmpty()){discordBrowse("");return true;}
        if(panel.equals("discordFind")){open("discord");return true;}
        if(mediaFind()){open(panel.equals("gifFind")?"gif":"stickers");return true;}
        if(panel.equals("translation"))open("translate");
        else if(panel.equals("clipAdd"))open("clip");
        else if(panel.equals("voice"))send("stopVoice","");
        else if(!panel.isEmpty())open(panel.equals("find")?"emoji":"");
        else if(layer!=ABC){layer=ABC;refresh();}
        else return false;
        return true;
    }
    String panel(){return panel;}
    private boolean mediaFind(){return panel.equals("gifFind")||panel.equals("stickerFind");}
    boolean mediaEnabled(){return !secret&&!noData&&!cfg.yes("incognito")&&cfg.yes("tenor")&&!previewOnly;}
    boolean discordTab(){return discordApp&&!previewOnly;}
    boolean discordAllowed(){
        return discordTab()&&discordText&&!secret&&!privateMode&&!cfg.yes("incognito")&&cfg.number("mode/"+DiscordApi.PACKAGE,0)!=2;
    }
    void discordBrowse(String term){
        if(!discordAllowed())return;
        discordTerm=term.trim();open("discord");
    }
    private ExpressionPanel expressions(){return discord!=null?discord:media!=null?media:picker;}
    int surfaceColor(){
        ExpressionPanel expressions=expressions();
        return expressions!=null?expressions.c[0]:Board.palette(cfg)[0];
    }
    private void closeMedia(){
        if(media!=null){media.dispose();removeView(media);media=null;}
        if(picker!=null){removeView(picker);picker=null;}
        if(discord!=null){discord.dispose();removeView(discord);discord=null;}
    }
    void mediaSearch(boolean stickers,String term){
        if(!mediaEnabled())return;
        mediaTerm=term;
        open(stickers?"stickerFind":"gifFind");
    }
    void mediaBrowse(boolean stickers,String term){
        if(!mediaEnabled())return;
        mediaTerm=term;
        open(stickers?"stickers":"gif");
    }
    void mediaDelete(){send("del","");}
    void resetEmojiSearch(){search="";open("emoji");}
    void commitEmoticon(String value){send("glyph",value);}
    void open(String mode){
        if(mode.equals("discord")&&!discordTab()||mode.equals("discordFind")&&!discordAllowed())return;
        if(mode.equals("emoticons")&&discordTab())mode="discord";
        boolean browse=mode.equals("gif")||mode.equals("stickers");
        boolean typing=mode.equals("gifFind")||mode.equals("stickerFind");
        if((browse||typing)&&!mediaEnabled())return;
        if(noData&&(mode.equals("clip")||mode.equals("clipAdd")||mode.equals("translate")||mode.equals("reply")))return;
        if(!browse&&!typing)mediaTerm="";
        if(!mode.equals("discord")&&!mode.equals("discordFind"))discordTerm="";
        boolean wasPicker=expressions()!=null;
        closeMedia();
        if(!mode.equals("translation")){
            cancelTranslation();
            if(!mode.equals("translate")||!panel.equals("translation")){
                if(!(mode.equals("emoji")||mode.equals("find"))||!(panel.equals("emoji")||panel.equals("find")))search="";
            }
        }
        closeClipboard();
        panel=mode;showTools=false;message="";
        if(!mode.equals("reply"))replies=Collections.emptyList();
        if(mode.equals("clip")){
            clipboard=new ClipPanel(this,cfg,clips,art);
            addView(clipboard,new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT));
        }
        if(browse){
            media=new TenorPanel(this,cfg,art,mode.equals("stickers"),mediaTerm,host);
            addView(media,new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT));
        }
        if(mode.equals("emoji")||mode.equals("emoticons")){
            picker=new EmojiPanel(this,cfg,art,emoji,mode.equals("emoticons"),search);
            addView(picker,new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT));
        }
        if(mode.equals("discord")){
            discord=new DiscordPanel(this,cfg,art,host,discordTerm);
            addView(discord,new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT));
        }
        if(mode.equals("discordFind"))search=discordTerm;
        if(host!=null&&wasPicker!=(expressions()!=null))host.surfaceChanged();
        if(typing)search=mediaTerm;
        if(mode.equals("reply")&&!noData)replies=Replies.forText(clips.read(false),bn);
        if(localInput()){searchShift=false;layer=ABC;}
        getFaces();refresh();resize();
        if(a11y!=null&&a11y.isEnabled())sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
    }
    void backToLetters(){layer=ABC;resize();}
    void afterSeparator(){if(layer!=ABC&&cfg.yes("autoSymbols"))backToLetters();}
    private boolean localInput(){return mediaFind()||panel.equals("discordFind")||panel.equals("find")||panel.equals("clipAdd")||panel.equals("translate");}
    private boolean editing(){return panel.isEmpty()||localInput();}
    private boolean digits(){return input!=TEXT_INPUT&&!localInput();}
    private boolean capitals(){return localInput()?searchShift:upper;}
    private boolean bengali(){return bn&&!forcedAscii;}
    private int px(float v){return Math.round(v*dp);}
    @Override protected void onMeasure(int wSpec,int hSpec){
        int w=MeasureSpec.getSize(wSpec);
        if(w<=0)w=getResources().getDisplayMetrics().widthPixels;
        int screen=getResources().getDisplayMetrics().heightPixels;
        boolean landscape=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        ExpressionPanel expressions=expressions();
        if(expressions!=null){
            int h=resolveSize(ExpressionPanel.preferredHeight(w,screen,dp,landscape),hSpec);
            build(w,h);
            expressions.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
            setMeasuredDimension(w,h);return;
        }
        boolean bd=bengali()&&!digits();
        strip=(cfg.yes("strip")&&(!secret||inlineRow.getChildCount()>0)&&!digits()||!panel.isEmpty())&&!previewOnly;
        if(previewOnly)strip=true;
        showDigits=(cfg.yes("number")||secret)&&!digits();
        compactRows=bd;
        int limit=previewOnly?Integer.MAX_VALUE:Math.round(screen*(landscape?.68f:.56f));
        if(MeasureSpec.getMode(hSpec)!=MeasureSpec.UNSPECIFIED)limit=Math.min(limit,MeasureSpec.getSize(hSpec));
        int hints=mediaFind()&&!landscape&&limit>=px(224)?px(33):0;
        KeyMetrics m=new KeyMetrics(dp,bd,landscape,strip,showDigits,cfg.number("height",100),limit-hints);
        int h=resolveSize(m.height+hints,hSpec);
        top=m.header+hints;barHeight=m.bar;inset=m.inset;row=m.row;baseRow=m.bottom;numHeight=m.number;
        build(w,h);
        LayoutParams lp=(LayoutParams)inline.getLayoutParams();
        lp.leftMargin=(int)left+px(48);lp.topMargin=0;lp.width=(int)Math.max(1,width-px(52));lp.height=(int)barHeight;
        inline.measure(MeasureSpec.makeMeasureSpec(lp.width,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(lp.height,MeasureSpec.EXACTLY));
        if(clipboard!=null){
            clipboard.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(w,h);
    }
    private Key add(String command,String data,String text,int style,float x,float y,float w,float h){
        Key k=new Key(command,data,text,style,x,y,w,h);keys.add(k);return k;
    }
    private Key icon(String name,String glyph,String desc,int style,float x,float y,float w,float h){
        return add(name,"","",style,x,y,w,h).icon(glyph).say(desc);
    }
    private Key text(String label,int kind,float x,float y,float w,float h){
        return add("","",label,kind,x,y,w,h);
    }
    private void build(int w,int h){
        keys.clear();firstTool=-1;
        if(expressions()!=null){
            inline.setVisibility(GONE);return;
        }
        if(row<=0)return;
        hand=previewOnly?0:cfg.number("hand",0);
        float side=(hand==1||hand==2)?Math.min(w*.22f,dp*112):0;
        left=dp*2+(hand==2?side:0);width=w-side-dp*4;
        gap=hand==3&&editing()&&!digits()?Math.min(width*.16f,dp*110):0;
        kw=(width-gap)/10;
        usable=h-inset-top;
        alphabet=top+numHeight;
        if(side>0&&clipboard==null){
            float sideX=hand==1?w-side:0;
            icon("wide","keyboard","Full width",TOOL,sideX,h*.25f,side,h*.16f);
            icon("flip",hand==1?"right":"left","Move keyboard",TOOL,sideX,h*.42f,side,h*.16f);
            icon("height","height","Resize",TOOL,sideX,h*.59f,side,h*.16f);
        }
        boolean withInline=inlineRow.getChildCount()>0&&panel.isEmpty()&&!showTools&&strip&&message.isEmpty();
        int visibility=withInline?VISIBLE:GONE;
        if(inline.getVisibility()!=visibility)inline.setVisibility(visibility);
        if(editing()){
            if(digits())numberKeys();
            else letters();
            paintedUpper=capitals();paintedLock=locked;paintedBn=bengali();
            paintedMarks=bengali()&&Writing.consonantEnd(prefix);
            firstTool=keys.size();
            if(strip){
                if(panel.equals("find"))findBar();
                else if(localInput())draftBar();
                else toolbar(withInline);
            }
        }else panels();
    }
    private void toolbar(boolean withInline){
        float h=barHeight,unit=Math.min(dp*46,width/6.5f);
        float x=left+unit,w=width-unit;
        float side=unit/2-dp*2,span=width-side*2;
        icon("tools",privateMode?"private":"tools",privateMode?"Private keyboard tools":"Tools",TOOL,left-dp*2,0,unit,h);
        if(withInline)return;
        if(!message.isEmpty()){text(message,HEAD,x,0,w,h).size(14);return;}
        if(!choices.isEmpty()&&!showTools){
            float end=unit-dp*2;
            float cell=(w-end)/3;
            for(int i=0;i<Math.min(3,choices.size());i++){
                Choice item=choices.get(i);
                int column=choices.size()==1&&!item.code.equals("raw")?1:i;
                boolean proof=item.code.equals("proof")||item.code.equals("restore");
                add(item.code,item.value,item.label,CHIP,x+column*cell,0,cell,h)
                        .selected(item.code.equals("correct")||proof);
            }
            if(!noData)icon("mic","mic","Voice typing",ROUND,left+width-side-unit/2,0,unit,h);
            else icon("bar","more","Toolbar",TOOL,left+width-side-unit/2,0,unit,h);
            return;
        }
        String[] ids=noData?new String[]{"emoji","edit","settings","undo"}:new String[]{"translate","clip","settings","mic"};
        for(int i=1;i<=4;i++){
            String id=showTools&&i==4?"bar":ids[i-1];
            float centre=left+side+span*i/4;
            icon(id,id.equals("bar")?"keyboard":id,describe(id),id.equals("mic")?ROUND:TOOL,centre-unit/2,0,unit,h);
        }
    }
    private static String describe(String id){
        for(int i=0;i<CARDS.length;i++)if(id.equals(CARDS[i]))return NAMES[i];
        switch(id){
            case "mic":return "Voice typing";
            case "translate":return "Translate";
            case "bar":return "Toggle toolbar";
            case "lang":return "Switch language";
            default:return Writing.title(id);
        }
    }
    private float keyX(float base){return left+base*kw+(base>=5?gap:0);}
    private Key key(String code,String value,String caption,int kind,float x,float y,float units,float height){
        float width=units*kw+(x<5&&x+units>5?gap:0);
        return add(code,value,caption,kind,keyX(x),y,width,height);
    }
    private Key special(String id,String symbol,String desc,float x,float y,float units){
        return key(id,"","",FUNC,x,y,units,row).icon(symbol).say(desc);
    }
    private void letters(){
        boolean bd=bengali();
        String tail=localInput()?search:prefix;
        if(showDigits&&layer==ABC){
            for(int i=0;i<10;i++){
                String v=Keys.digit(i+1,bd);
                key("type",v,v,DIGIT,i,top,1,numHeight).alts(Keys.digit(i+1,!bd));
            }
        }
        if(layer==ABC){
            String[][] rows=bd?Keys.BD:Keys.UK;
            for(int r=0;r<rows.length;r++){
                String[] line=rows[r];
                float start=bd?0:(10-line.length)*.5f;
                float y=alphabet+row*r;
                for(int j=0;j<line.length;j++){
                    String base=line[j];
                    String v=bd&&cfg.yes("dependents")?Writing.dependent(base,tail):base;
                    if(!bd&&capitals())v=v.toUpperCase(Writing.UK);
                    Key k=key("type",v,Keys.visual(v),LETTER,start+j,y,1,row);
                    k.glide=true;
                    String symbol="";
                    if(!bd&&r==0&&!showDigits)symbol=Keys.digit(j+1,false);
                    else if(!bd&&r>0&&cfg.yes("longSymbols"))symbol=ALTS[(r==1?0:9)+j];
                    if(bd&&"্".equals(base))symbol="ং";
                    k.quiet=bd&&base.equals(v)&&Writing.VOWELS.contains(base);
                    if(!symbol.isEmpty())k.hint(Keys.visual(symbol));
                    LinkedHashSet<String> alternatives=new LinkedHashSet<>();
                    if(!base.equals(v)&&bd)alternatives.add(base);
                    if(!symbol.isEmpty())alternatives.add(symbol);
                    if(bd&&base.equals("অ"))alternatives.add("অ্যা");
                    if(bd&&base.equals("র")){alternatives.add("র্");alternatives.add("্র");}
                    if(bd&&base.equals("য"))alternatives.add("্য");
                    if(bd&&r==0)alternatives.add(Keys.digit(j+1,true));
                    if(!bd&&r>0)alternatives.add(ALTS[(r==1?0:9)+j]);
                    String[] items=holds.get(base);
                    if(items!=null)for(String s:items)alternatives.add(capitals()&&!bd?s.toUpperCase(Writing.UK):s);
                    alternatives.remove(v);alternatives.remove("");
                    if(!alternatives.isEmpty())k.alts(alternatives.toArray(new String[0]));
                }
            }
            float base=alphabet+row*(rows.length-1);
            if(!bd)special("shift",locked&&!localInput()?"lock":capitals()?"upper":"shift",locked&&!localInput()?"Caps lock":"Shift",0,base,1.5f)
                    .selected(capitals());
            special("del","del","Backspace",bd?9:8.5f,base,bd?1:1.5f);
        }else{
            String[] lines=bd?(layer==SYM?Keys.BD_SYMBOL:Keys.BD_MORE):(layer==SYM?Keys.SYMBOL:Keys.MORE);
            float height=(usable-baseRow)/3;
            for(int r=0;r<lines.length;r++){
                String[] line=lines[r].split(" ");
                float start=(10-line.length)*.5f;
                float y=top+height*r;
                for(int j=0;j<line.length;j++){
                    String v=line[j];
                    Key k=key("type",v,Keys.visual(v),LETTER,start+j,y,1,height);
                    switch(v){
                        case "£":case "$":case "৳":k.alts("£","৳","$","€","₹","¥","₩","¢");break;
                        case "\"":k.alts("“","”","«","»","„");break;
                        case "'":k.alts("‘","’","‚","`");break;
                        case "-":k.alts("–","—","_","−");break;
                        case "?":k.alts("¿","‽");break;
                        case "!":k.alts("¡","‼");break;
                        case "0":case "০":k.alts("⁰","∅","°",bd?"0":"০");break;
                        default:if(r==0&&layer==SYM)k.alts(Keys.digit(j+1,!bd),"¹²³⁴⁵⁶⁷⁸⁹⁰".substring(j,j+1));
                    }
                }
            }
            key("extra","",layer==SYM?"=\\<":"?123",FUNC,0,top+height*2,1.5f,height).size(15);
            key("del","","",FUNC,8.5f,top+height*2,1.5f,height).icon("del").say("Backspace");
        }
        float y=top+usable-baseRow;
        String sym=layer==ABC?(bd?"?১২৩":"?123"):(bd?"কখগ":"ABC");
        key("symbols","",sym,FUNC,0,y,1.5f,baseRow).size(15.5f).say(layer==ABC?"Symbols":"Letters");
        String comma=layer==ABC?(email?"@":url?"/":","):",";
        Key commaKey=key("type",comma,comma,LETTER,1.5f,y,1,baseRow);
        boolean dedicated=cfg.yes("emojiKey")&&!secret&&!localInput();
        if(!secret&&layer==ABC&&!dedicated&&!localInput()&&!email&&!url){
            commaKey.hint("smile").alts("☺",",","⋮","@","/",";",":","!","?").say("Comma, hold for emoji");
        }else if(localInput())commaKey.alts(",","@","/",";",":","!","?");
        else commaKey.alts("⋮",",","@","/",";",":","!","?");
        float next=2.5f;
        if(cfg.yes("languageKey")&&!forcedAscii){
            key("lang","","",LETTER,next,y,1,baseRow).icon("globe").say("Switch language");next++;
        }
        if(layer!=ABC){
            key("type","/","/",LETTER,next,y,1,baseRow).alts("\\","|","@");next++;
        }else if(dedicated){
            key("emoji","","",LETTER,next,y,1,baseRow).icon("smile").say("Emoji");next++;
        }
        float end=7.5f;
        if(bd&&layer==ABC){
            end-=1;
            key("joiner","","",LETTER,end,y,1,baseRow).icon("joiner")
                .say("Zero-width non-joiner, hold for joiner").alts("ZWJ","ZWNJ");
        }else if(layer!=ABC){end-=1;key("type","_","_",LETTER,end,y,1,baseRow).alts("-","+","=");}
        String spaceLabel=bd?"বাংলা":"English";
        if(gap>dp*30){
            float half=(end-next)*kw/2;
            add("space","","",SPACE,keyX(next),y,half,baseRow).icon("space").say("Space");
            add("space","",bd?"বাংলা":"EN",SPACE,keyX(next)+half+gap,y,half,baseRow).say("Space");
        }else key("space","",spaceLabel,SPACE,next,y,end-next,baseRow).say("Space");
        String dot=bd&&!email&&!url&&layer==ABC?"।":".";
        Key punct=key("type",dot,dot,LETTER,7.5f,y,1,baseRow);
        if(email||url)punct.alts(".com",".co.uk",".bd",".net",".org",".com.bd");
        else punct.alts("?", "!",",","।",".",":",";","…","@","'","\"","(",")","-","/","&");
        Key ret=key("enter","","",ENTER,8.5f,y,1.5f,baseRow).say("Enter");
        if(panel.equals("find")||mediaFind()||panel.equals("discordFind"))ret.icon("search").say("Show results");
        else if(panel.equals("clipAdd"))ret.icon("check").say("Save clip");
        else if(panel.equals("translate"))ret.icon("translate").say("Translate on device");
        else if(!actionLabel.isEmpty()) {
            keys.remove(ret);key("enter","",actionLabel,ENTER,8.5f,y,1.5f,baseRow).size(14);
        }else ret.icon(action).say(describe(action));
    }
    private void numberKeys(){
        boolean tel=input==PHONE,date=input==DATETIME;
        String[] side=tel?new String[]{"*","#","+",""}:date?new String[]{"/",":","-",""}:
                new String[]{signed?"-":"",decimal?".":"",",",""};
        float cell=width/4;
        for(int i=0;i<12;i++){
            String v=i==9?(tel?",":date?"·":signed?"+":decimal?",":""):
                    i==11?(tel?";":date?" ":decimal?".":""):Keys.digit(i==10?0:i+1,bengali());
            float x=left+cell*(i%3),y=top+row*(i/3);
            if(i==11){icon("del","del","Backspace",FUNC,x,y,cell,row);continue;}
            if(v.isEmpty())continue;
            Key k=add("type",v,v,LETTER,x,y,cell,row);
            if(tel&&i>=1&&i<=8)k.hint(new String[]{"ABC","DEF","GHI","JKL","MNO","PQRS","TUV","WXYZ"}[i-1]);
            if(i==10&&tel)k.alts("+");
            if(i!=9&&!tel)k.alts(Keys.digit(i==10?0:i+1,!bengali()));
        }
        for(int r=0;r<4;r++){
            float x=left+cell*3,y=top+row*r;
            if(r==3)icon("enter",action,"Enter",ENTER,x,y,cell,row);
            else if(!side[r].isEmpty())add("type",side[r],side[r],FUNC,x,y,cell,row);
            else if(r==0)icon("left","left","Left",FUNC,x,y,cell,row);
            else icon("right","right","Right",FUNC,x,y,cell,row);
        }
    }


    private void head(String title){
        float side=Math.min(dp*48,width*.15f);
        icon("abc","back","Back to keyboard",TOOL,left,0,side,top);
        text(title,HEAD,left+side,0,width-2*side,top).size(16);
        if(panel.equals("voice"))icon("stopVoice","close","Stop listening",TOOL,left+width-side,0,side,top);
        else if(!panel.equals("tools"))icon("tools","tools","Tools",TOOL,left+width-side,0,side,top);
    }
    private Key tile(String code,String data,String name,String icon,int index,int cols,int rows){
        float cw=width/cols,ch=usable/rows;
        return add(code,data,name,CARD,left+cw*(index%cols),top+ch*(index/cols),cw,ch).icon(icon);
    }
    private void panels(){
        switch(panel){
            case "tools":
                head("Tools");
                for(int i=0;i<CARDS.length;i++){
                    String id=CARDS[i];
                    String caption=i==8&&hand!=0?"Layout":NAMES[i];
                    if((noData&&(id.equals("reply")||id.equals("clip")))||id.equals("reply")&&!cfg.yes("replies")){
                        id=i==1?"undo":"globe";caption=i==1?"Undo":"Language";
                    }
                    if(!mediaEnabled()&&(id.equals("gif")||id.equals("stickers"))){
                        id=i==4?"undo":"redo";caption=i==4?"Undo":"Redo";
                        if(noData&&i==4){id="switch";caption="Languages";}
                    }
                    Key k=tile(id,"",caption,id,i,4,3);
                    k.selected(id.equals("private")&&privateMode||id.equals("number")&&cfg.yes("number")||id.equals("hand")&&hand!=0);
                }
                break;
            case "edit":
                head("Text editing");
                String[] cmd={"undo","up","redo","selectAll","left","select","right","copy","start","down","end","cut","enterTab","paste","space","del"};
                String[] name={"Undo","Up","Redo","Select all","Left","Select","Right","Copy","Start","Down","End","Cut","Tab","Paste","Space","Delete"};
                for(int i=0;i<cmd.length;i++){
                    String op=cmd[i];
                    tile(op,"",name[i],op,i,4,4).selected(op.equals("select")&&selection);
                }
                break;
            case "switch":
                head("Change keyboard");
                button("chooseLang","en","English (UK)   ·   QWERTY",0,3,!bengali());
                button("chooseLang","bn","বাংলা (বাংলাদেশ)   ·   বাংলা",1,3,bengali());
                button("picker","","Android input methods",2,3,false);break;
            case "hand":
                head("Keyboard layout");
                String[] icons={"keyboard","left","right","all"};
                for(int i=0;i<4;i++)tile("shape",""+i,Config.HAND[i],icons[i],i,2,2).selected(hand==i);
                break;
            case "height":
                head("Resize");
                text("Keyboard height",HEAD,left,top+usable*.08f,width,usable*.18f);
                text(cfg.number("height",100)+"%",HEAD,left,top+usable*.25f,width,usable*.24f).size(29);
                icon("shorter","minus","Shorter",FUNC,left+width*.11f,top+usable*.28f,width*.19f,usable*.24f);
                icon("taller","plus","Taller",FUNC,left+width*.7f,top+usable*.28f,width*.19f,usable*.24f);
                add("resetHeight","","Reset",OPTION,left+width*.06f,top+usable*.66f,width*.42f,usable*.26f);
                add("abc","","Done",ACTIVE,left+width*.52f,top+usable*.66f,width*.42f,usable*.26f);
                break;
            case "theme":
                head("Keyboard theme");
                for(int i=0;i<Config.THEMES.length;i++)tile("chooseTheme",""+i,Config.THEMES[i],"theme",i,3,2)
                        .selected(cfg.number("theme",2)==i);
                break;
            case "clip":break; // A native scrolling child replaces the canvas here.
            case "translation":{
                boolean ok=!translated.isEmpty();
                float cell=Math.min(top,width/6);
                icon("draftBack","back","Edit translation",TOOL,left,0,cell,top);
                text(bengali()?"বাংলা → English":"English → বাংলা",HEAD,left+cell,0,width-cell*2,top).size(16);
                icon("abc","close","Close",TOOL,left+width-cell,0,cell,top);
                float button=Math.min(dp*46,usable*.3f);
                float note=usable-button;
                if(!ok){
                    text("No on-device translation available",HEAD,left,top+note*.04f,width,note*.34f).size(16);
                    text("Open this text in Google Translate?",SUB,left,top+note*.4f,width,note*.24f);
                    text(search,PLAIN,left+8*dp,top+note*.65f,width-16*dp,note*.25f).size(14);
                }
                add("draftBack","","Edit",OPTION,left+dp*6,top+note,width*.28f,button);
                add(ok?"insertTranslation":"googleTranslate","",ok?"Insert translation":"Open Google Translate",
                        ACTIVE,left+width*.28f+dp*7,top+note,width*.72f-dp*13,button).size(15);
                break;
            }
            case "reply":
                head("Replies to copied text");
                if(replies.isEmpty()){
                    text("Copy a message first",HEAD,left,top+usable*.24f,width,usable*.24f);
                    text("Reopen Replies to see local suggestions.",SUB,left,top+usable*.46f,width,usable*.20f);
                }else for(int i=0;i<replies.size();i++)button("pasteText",replies.get(i),replies.get(i),i,3,false);
                break;
            case "candidates":
                head("Suggestions");
                int n=choices.size();
                int cols=n<=4?1:2;
                int rows=Math.min(4,(n+cols-1)/cols);
                int count=Math.min(8,n);
                for(int i=0;i<count;i++){
                    Choice ch=choices.get(i);
                    add(ch.code,ch.value,ch.label,OPTION,left+(i%cols)*width/cols,top+(i/cols)*usable/rows,width/cols,usable/rows);
                }
                break;
            case "voice":
                head("Voice typing");
                icon("stopVoice","mic","Stop listening",ROUND,left+width*.38f,top+usable*.13f,width*.24f,usable*.37f).selected(true);
                text(voiceState,HEAD,left+dp*8,top+usable*.5f,width-dp*16,usable*.25f);
                text("Tap the microphone to stop",SUB,left,top+usable*.72f,width,usable*.14f);
                break;
        }
    }
    private void button(String code,String data,String title,int i,int count,boolean selected){
        float h=usable/count;
        add(code,data,title,selected?ACTIVE:OPTION,left+dp*6,top+i*h,width-12*dp,h);
    }
    private void draftBar(){
        if(mediaFind()||panel.equals("discordFind")){mediaDraft();return;}
        boolean translate=panel.equals("translate");
        float slot=Math.min(width/6,dp*42),w=width-slot*3;
        icon("draftBack","back","Cancel",TOOL,left,0,slot,barHeight);
        String hint=translate?(bengali()?"বাংলা → English":"English → বাংলা"):"Add a pinned clip";
        String value=translating?"Translating…":search.isEmpty()?hint:search.replace('\n',' ');
        if(value.length()>28)value="…"+value.substring(value.offsetByCodePoints(value.length(),-Math.min(22,value.codePointCount(0,value.length()))));
        text(value,search.isEmpty()?SUB:HEAD,left+slot,0,w,barHeight).size(15);
        if(search.isEmpty())icon("draftPaste","paste","Paste into draft",TOOL,left+slot+w,0,slot,barHeight);
        else icon("clearSearch","close","Clear draft",TOOL,left+slot+w,0,slot,barHeight);
        icon("enter",translate?"translate":"check",translate?"Translate on device":"Save clip",ROUND,
                left+slot*2+w,0,slot,barHeight).selected(!search.trim().isEmpty());
    }
    private void mediaDraft(){
        boolean gif=panel.equals("gifFind"),local=panel.equals("discordFind");
        String hint=bengali()?(gif?"GIF খুঁজুন":"স্টিকার খুঁজুন"):(gif?"Search GIFs":"Search stickers");
        if(local)hint=bengali()?"Discord ইমোজি খুঁজুন":"Search Discord emoji";
        float unit=Math.min(width/6,dp*42),w=width-3*unit;
        icon("draftBack","back",local?"Back to Discord emoji":"Back to Tenor",TOOL,left,0,unit,barHeight);
        String value=search.isEmpty()?hint:search;
        if(value.codePointCount(0,value.length())>23)value="…"+value.substring(value.offsetByCodePoints(value.length(),-22));
        text(value+(search.isEmpty()?"":"│"),search.isEmpty()?SUB:HEAD,left+unit,0,w,barHeight).size(15);
        if(search.isEmpty())icon("draftPaste","paste","Paste into search",TOOL,left+unit+w,0,unit,barHeight);
        else icon("clearSearch","close","Clear search",TOOL,left+unit+w,0,unit,barHeight);
        icon("enter","search",local?"Search Discord emoji":"Search Tenor",ROUND,left+unit*2+w,0,unit,barHeight).selected(true);
        if(local||top-barHeight<dp*27)return;
        List<String> options=TenorHints.completions(search);
        float h=top-barHeight-dp*2;
        if(options.isEmpty()){
            text(bengali()?"Tenor-এ খুঁজতে 🔍 চাপুন":"Search on Tenor",SUB,left,barHeight,width,h).size(12);
        }else for(int i=0;i<options.size();i++){
            String label=options.get(i);float cell=width/options.size();
            add("submitMedia",label,label,OPTION,left+i*cell,barHeight,cell,h).size(13);
        }
    }
    private void finishDraft(){
        if(panel.equals("discordFind")){discordBrowse(search);return;}
        if(mediaFind()){mediaBrowse(panel.equals("stickerFind"),search.trim());return;}
        if(search.trim().isEmpty())return;
        if(panel.equals("clipAdd")){clips.save(search);open("clip");}
        else if(panel.equals("translate")&&!translating){
            translating=true;refresh();
            translation.request(search,bengali(),value->{
                if(noData||!panel.equals("translate"))return;
                translating=false;translated=value==null?"":value;open("translation");
            });
        }
    }
    private void cancelTranslation(){
        translation.cancel();translated="";translating=false;
    }
    private void externalTranslation(){
        if(noData||search.trim().isEmpty())return;
        android.net.Uri uri=new android.net.Uri.Builder().scheme("https").authority("translate.google.com")
            .appendQueryParameter("sl",bengali()?"bn":"en").appendQueryParameter("tl",bengali()?"en":"bn")
            .appendQueryParameter("text",search).appendQueryParameter("op","translate").build();
        try{
            getContext().startActivity(new Intent(Intent.ACTION_VIEW,uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            open("");
        }catch(ActivityNotFoundException|SecurityException e){
            open("translate");
            Toast.makeText(getContext(),"No app can open Google Translate",Toast.LENGTH_SHORT).show();
        }
    }
    private void findBar(){
        float size=width/7;
        icon("emoji","back","Results",TOOL,left,0,size,top);
        int n=Math.min(faces.size(),5);
        if(search.isEmpty())text(bengali()?"ইমোজি খুঁজুন":"Type an emoji name",SUB,left+size,0,size*5,top);
        else if(n==0)text(search+"  ·  No results",SUB,left+size,0,size*5,top);
        else for(int i=0;i<n;i++)face(faces.get(i),left+size*(i+1),0,size,top);
        icon("clearSearch","close","Clear search",TOOL,left+6*size,0,size,top);
    }
    private void face(Emoji.Entry e,float x,float y,float w,float h){
        Key key=add("glyph",e.glyph,e.glyph,FACE,x,y,w,h).say(e.description);
        if(e.tones.length>0)key.alts(e.tones);
    }
    private final RectF shape=new RectF();
    private final Rect glyphBounds=new Rect();
    private final Path trail=new Path();
    private final Paint tracePaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private void round(Canvas c,RectF box,float radius,int color){
        paint.setColor(color);paint.setStyle(Paint.Style.FILL);c.drawRoundRect(box,radius,radius,paint);
    }
    private void label(Canvas c,String text,float x,float y,float maxWidth,float size,int color,boolean bold){
        if(text==null||text.isEmpty()||maxWidth<1||size<=0)return;
        paint.setColor(color);paint.setStyle(Paint.Style.FILL);paint.setTypeface(bold?medium:Typeface.DEFAULT);
        paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(size);
        float actual=paint.measureText(text);
        if(actual>maxWidth&&actual>0)paint.setTextSize(size*Math.max(.73f,maxWidth/actual));
        CharSequence display=paint.measureText(text)>maxWidth?TextUtils.ellipsize(text,paint,maxWidth,TextUtils.TruncateAt.END):text;
        float mid=-(paint.ascent()+paint.descent())*.5f;
        c.drawText(display,0,display.length(),x,y+mid,paint);
    }
    private static int muted(int color,int base,float ratio){
        return Color.rgb(Math.round(Color.red(color)*ratio+Color.red(base)*(1-ratio)),
                Math.round(Color.green(color)*ratio+Color.green(base)*(1-ratio)),
                Math.round(Color.blue(color)*ratio+Color.blue(base)*(1-ratio)));
    }
    private void drawIcon(Canvas c,String name,float x,float y,float size,int tint){
        art.draw(c,name,x,y,size,tint);
    }
    private void keyFace(Canvas c,Key k,boolean pressed,boolean borders){
        RectF r=k.bounds;float cx=r.centerX(),cy=r.centerY(),w=r.width(),h=r.height();
        boolean compact=compactRows&&layer==ABC&&editing();
        float hMargin=Math.min(dp*2.5f,w*.093f);
        float v=Math.min(dp*(compact?3f:4.875f),h*(compact?.084f:.097f));
        int tint=colour[4],bg=0,kind=k.kind;
        float radius=Math.min(6f*dp,h*.19f);
        float size=dp*24,ico=dp*24;
        boolean bold=false;
        shape.set(r);shape.inset(hMargin,v);
        switch(kind){
            case LETTER:{
                boolean bottom=r.bottom>=top+usable-.6f&&!digits();
                boolean period=k.value.equals(".")||k.value.equals("।");
                bg=borders?(period&&bottom?colour[2]:colour[1]):0;
                if(k.quiet)tint=muted(colour[4],colour[1],.55f);
                if(k.icon.equals("globe")||k.icon.equals("smile"))ico=dp*23.5f;
                if(!bottom&&compact)size=Math.min(h*.72f,dp*26);
                else size=Math.min(h*.59f,dp*24);
                if(bottom&&k.value.equals("।"))size=dp*20;
                if(k.icon.equals("joiner"))ico=dp*24;
                break;
            }
            case FUNC:
                bg=colour[2];tint=colour[4];
                if(k.action.equals("symbols")||k.action.equals("find"))radius=h/2;
                if(k.action.equals("del")&&compact)ico=dp*28;
                if(k.action.equals("shift")&&k.icon.equals("lock"))tint=colour[7];
                if(k.action.equals("del")&&!compact)ico=dp*30;
                if(k.action.equals("shift"))ico=dp*23;
                break;
            case ENTER:
                bg=colour[3];tint=colour[6];radius=h/2;ico=dp*30;break;
            case SPACE:case DIGIT:
                bg=(borders||kind==SPACE)?colour[1]:0;
                size=dp*(kind==SPACE?(bengali()?14.5f:12.5f):18);break;
            case TOOL:case ROUND:{
                tint=k.selected?colour[7]:colour[4];ico=dp*23;
                float half=Math.min(dp*17,Math.min(w,h)*.43f);
                if(k.size>0)ico=k.size*dp;
                shape.set(cx-half,cy-half,cx+half,cy+half);
                if(kind==ROUND||k.selected)bg=k.selected?colour[3]:colour[1];
                if(k.icon.equals("tools"))ico=dp*28;
                if(k.icon.equals("private")){bg=colour[7];tint=colour[0];ico=dp*20;}
                if(k.selected)tint=colour[6];
                radius=half;
                break;
            }
            case CHIP:
                size=dp*(Writing.bangla(k.label)?17:16);tint=k.selected?colour[7]:colour[4];bold=k.selected;
                shape.inset(0,dp*2);
                if(k.action.equals("proof")||k.action.equals("restore")){bg=colour[2];radius=h/2;}
                else if(r.right<left+width-dp*46){
                    paint.setColor((colour[5]&0xffffff)|0x50000000);paint.setStrokeWidth(Math.max(1,dp*.65f));
                    c.drawLine(r.right,cy-h*.21f,r.right,cy+h*.21f,paint);
                }
                break;
            case CARD:
                bg=k.selected?colour[3]:colour[1];tint=colour[k.selected?6:4];radius=dp*13;
                shape.inset(dp*1.3f,dp*.8f);ico=Math.min(dp*23,h*.36f);size=Math.min(dp*12.4f,h*.225f);break;
            case ACTIVE:case OPTION:
                bg=kind==ACTIVE?colour[3]:colour[1];tint=kind==ACTIVE?colour[6]:colour[4];radius=dp*12;
                shape.inset(dp*1.5f,dp*1.2f);size=dp*16;break;
            case FACE:
                size=Math.min(dp*30,Math.min(w,h)*.73f);if(k.alts!=null){
                    paint.setColor((colour[5]&0xffffff)|0x80000000);c.drawCircle(r.right-4*dp,r.bottom-4*dp,1.6f*dp,paint);
                }break;
            case HEAD:bold=true;size=dp*17;break;
            case SUB:tint=colour[5];size=dp*14;break;
            default:break;
        }
        if(pressed)bg=colour[8];
        if(bg!=0){
            round(c,shape,radius,bg);
        }
        if(!k.icon.isEmpty()){
            float iy=kind==CARD?cy-h*.125f:cy;
            if(kind==CARD&&k.action.equals("chooseTheme")){
                int index=Integer.parseInt(k.value);
                int[] pal=index==0?colour:COLOURS[index-1];
                paint.setColor(pal[5]);c.drawCircle(cx,iy,ico*.68f,paint);
                paint.setColor(pal[3]);c.drawCircle(cx,iy,ico*.52f,paint);
                if(k.selected)ink.draw(c,"done",cx,iy,ico*.76f,pal[6]);
            }else drawIcon(c,k.icon,cx,iy,Math.min(ico,Math.min(w,h)*.8f),tint);
        }
        if(!k.hint.isEmpty()){
            float hintSize=Math.min(dp*10.5f,h*.24f);
            if(k.hint.equals("smile")){
                drawIcon(c,"smile",cx,cy-h*.16f,dp*13,colour[4]);
            }else if(k.value.equals("্")){
                label(c,k.hint,shape.right-dp*6,shape.top+dp*6,dp*13,dp*10,colour[4],false);
            }else{
                float hx=shape.right-Math.max(dp*4.8f,hintSize*.35f*k.hint.length()+dp);
                label(c,k.hint,hx,shape.top+hintSize*.67f,w*.72f,hintSize,colour[4],false);
            }
        }
        if(k.size>0)size=dp*k.size;
        if(!k.label.isEmpty()){
            float y=kind==CARD?cy+h*.195f:cy;
            if(k.hint.equals("smile")){y+=dp*1.5f;size=dp*20;}
            if(kind==LETTER&&!k.hint.equals("smile")&&k.glide&&Writing.bangla(k.value))y+=dp*.25f;
            float margin=(kind==CHIP||kind==OPTION||kind==HEAD||kind==SUB||kind==CARD)?10*dp:4*dp;
            size=Math.min(size,Math.max(8*dp,h*.72f));
            float max=w-margin;
            if(kind==LETTER&&k.glide&&Writing.bangla(k.value)){
                paint.setColor(tint);paint.setTextAlign(Paint.Align.CENTER);
                paint.setTypeface(Typeface.DEFAULT);paint.setTextSize(size);
                float width=paint.measureText(k.label);
                float inner=shape.width()-dp*2.5f;
                if(width>inner)paint.setTextScaleX(Math.max(.72f,inner/width));
                // Centre the actual Bengali ink (including dependent marks), not Latin font metrics.
                paint.getTextBounds(k.label,0,k.label.length(),glyphBounds);
                float baseline=y-glyphBounds.exactCenterY();
                c.drawText(k.label,cx,baseline,paint);paint.setTextScaleX(1);
            }else label(c,k.label,cx,y,max,size,tint,bold);
            if(kind==CHIP&&k.action.equals("raw")&&misspelled){
                float half=Math.min(w*.39f,paint.measureText(k.label)*.5f);
                paint.setColor(cfg.dark()?0xffffa9a2:0xffb54342);
                for(float j=-half;j<half;j+=dp*3)c.drawCircle(cx+j,cy+dp*12,dp*.78f,paint);
            }
        }
    }
    @Override protected void onDraw(Canvas c){
        c.drawColor(colour[0]);
        boolean borders=cfg.yes("borders");
        for(Key k:keys){
            boolean pressed=pointer>=0&&downKey!=null&&k.action.equals(downKey.action)&&k.value.equals(downKey.value)
                    &&k.bounds.contains(downKey.bounds.centerX(),downKey.bounds.centerY())&&!gliding&&!sliding;
            keyFace(c,k,pressed,borders);
        }
        if(panel.equals("translation")&&!translated.isEmpty()){
            TextPaint body=new TextPaint(Paint.ANTI_ALIAS_FLAG);
            body.setColor(colour[4]);body.setTextSize(dp*18);
            float height=usable-Math.min(dp*46,usable*.3f)-dp*12;
            int lines=Math.max(1,(int)(height/(body.getFontSpacing()+dp*1.5f)));
            android.text.StaticLayout layout=android.text.StaticLayout.Builder
                .obtain(translated,0,translated.length(),body,Math.max(1,(int)(width-32*dp)))
                .setEllipsize(TextUtils.TruncateAt.END).setMaxLines(lines)
                .setIncludePad(false).setLineSpacing(dp,1).build();
            c.save();c.translate(left+dp*16,top+Math.max(0,(height-layout.getHeight())/2));
            layout.draw(c);c.restore();
        }
        if(gliding&&cfg.yes("trail")){
            tracePaint.setStrokeCap(Paint.Cap.ROUND);tracePaint.setStrokeJoin(Paint.Join.ROUND);
            tracePaint.setStyle(Paint.Style.STROKE);tracePaint.setColor((colour[7]&0xffffff)|0xb8000000);
            tracePaint.setStrokeWidth(dp*5.5f);c.drawPath(trail,tracePaint);
        }
        if(alternates!=null)drawPopup(c);
        else if(downKey!=null&&downKey.kind==LETTER&&!gliding&&!sliding&&!held&&cfg.yes("preview")&&!secret){
            RectF r=downKey.bounds;float w=Math.max(r.width(),dp*40),h=Math.min(dp*56,r.height()*1.16f);
            float x=Math.max(w*.5f+dp,Math.min(getWidth()-w*.5f-dp,r.centerX()));
            float y=Math.max(dp*2,r.top-h+dp);
            shape.set(x-w*.5f,y,x+w*.5f,y+h);
            round(c,shape,dp*10,colour[3]);
            label(c,downKey.label,x,y+h*.5f,w-dp*3,dp*29,colour[6],false);
        }
        if(sliding&&swipeWords>0){
            shape.set(left+width*.22f,dp*3,left+width*.78f,Math.max(top-dp*3,dp*36));
            round(c,shape,dp*20,colour[3]);
            label(c,"Delete "+swipeWords+(swipeWords==1?" word":" words"),shape.centerX(),shape.centerY(),shape.width()-dp*12,dp*14,colour[6],true);
        }
    }
    private String[] alternates;
    private int altIndex,altCols,altRows;
    private float altX,altY,altW,altH;
    private void popup(String[] options){
        alternates=options;altIndex=0;
        int max=Math.min(9,Math.max(3,(int)(getWidth()/(dp*37))));
        altRows=(options.length+max-1)/max;
        altCols=(options.length+altRows-1)/altRows;
        altW=Math.min(45*dp,(getWidth()-dp*10)/altCols);altH=Math.min(dp*46,(getHeight()-dp*14)/altRows);
        float total=altCols*altW;
        altX=Math.max(dp*5,Math.min(getWidth()-dp*5-total,downKey.bounds.centerX()-total*.5f));
        altY=Math.max(dp*5,downKey.bounds.top-altRows*altH-dp*5);
        int index=Math.max(0,Math.min(altCols-1,(int)((downKey.bounds.centerX()-altX)/altW)));
        String[] ordered=options.clone();
        for(int i=index;i>0;i--)ordered[i]=options[i-1];
        ordered[index]=options[0];altIndex=index;alternates=ordered;
        invalidate();
    }
    private void drawPopup(Canvas c){
        float r=dp*11;
        temp.set(altX-dp*4,altY-dp*4,altX+altW*altCols+dp*4,altY+altH*altRows+dp*4);
        shape.set(temp);shape.inset(-dp,-dp*1.5f);shape.offset(0,dp);
        round(c,shape,r,0x38000000);round(c,temp,r,colour[1]);
        for(int i=0;i<alternates.length;i++){
            float x=altX+(i%altCols)*altW,y=altY+(altRows-1-i/altCols)*altH;
            if(i==altIndex){shape.set(x,y,x+altW,y+altH);round(c,shape,r,colour[3]);}
            String label=alternates[i].equals("⋮")?"⚙":Keys.visual(alternates[i]);
            label(c,label,x+altW/2,y+altH/2,altW-2*dp,dp*(label.length()>3?18:21),i==altIndex?colour[6]:colour[4],false);
        }
    }


    private int pointer=-1,repeatCount;
    private long pressTime;
    private float startX,startY,lastX,lastY;
    private Key downKey;
    private boolean gliding,held,sliding,mayGlide;
    private Glide.Trace trace;
    private final Runnable hold=this::longPress;
    private final Runnable repeat=new Runnable(){
        @Override public void run(){
            if(pointer==-1||downKey==null||!held)return;
            activate(downKey);repeatCount++;
            handler.postDelayed(this,repeatCount<6?74:repeatCount<22?50:34);
        }
    };
    private void feedback(Key k,boolean hold){
        if(cfg.yes("vibrate")){
            int ms=cfg.number("strength",0);
            if(ms<=0)performHapticFeedback(hold?HapticFeedbackConstants.LONG_PRESS:HapticFeedbackConstants.KEYBOARD_TAP);
            else {
                Vibrator motor=getContext().getSystemService(Vibrator.class);
                if(motor!=null&&motor.hasVibrator()){
                    try{motor.vibrate(VibrationEffect.createOneShot(Math.min(55,ms*(hold?2:1)),VibrationEffect.DEFAULT_AMPLITUDE));}
                    catch(SecurityException ignored){}
                }
            }
        }
        if(!hold&&cfg.yes("sound")&&audio!=null){
            int effect=k==null?AudioManager.FX_KEYPRESS_STANDARD:k.action.equals("del")?AudioManager.FX_KEYPRESS_DELETE:k.action.equals("enter")?
                    AudioManager.FX_KEYPRESS_RETURN:k.action.equals("space")?AudioManager.FX_KEYPRESS_SPACEBAR:AudioManager.FX_KEYPRESS_STANDARD;
            if(audio.getRingerMode()==AudioManager.RINGER_MODE_NORMAL)
                audio.playSoundEffect(effect,cfg.number("volume",35)/100f);
        }
    }
    private Key hit(float x,float y){
        x=Math.max(0,Math.min(getWidth()-1,x));
        if(y>=getHeight()-inset)y=getHeight()-inset-1;
        if(x<left&&left<=dp*3)x=left;
        if(x>=left+width&&getWidth()-left-width<dp*3)x=left+width-1;
        for(int i=keys.size()-1;i>=0;i--){
            Key k=keys.get(i);if(k.bounds.contains(x,y)&&!k.action.isEmpty()&&permitted(k))return k;
        }
        return null;
    }
    private void stopTouch(){
        handler.removeCallbacks(hold);handler.removeCallbacks(repeat);
        gliding=held=sliding=mayGlide=false;downKey=null;trace=null;alternates=null;swipeWords=0;
        repeatCount=0;pointer=-1;trail.rewind();invalidate();
    }
    private void point(float x,float y){
        if(trace==null)return;
        if(gap>0&&x>left+5*kw)x-=Math.min(gap,x-left-5*kw);
        float gx=(x-left)*2/kw-1,gy=(y-alphabet)*2/row-1;
        trace.point(Math.max(-.7f,Math.min(18.7f,gx)),Math.max(-.7f,Math.min(bengali()?8.7f:4.7f,gy)));
    }
    private void begin(MotionEvent e,int index){
        float x=e.getX(index),y=e.getY(index);
        stopTouch();
        Key k=hit(x,y);
        if(k==null)return;
        pointer=e.getPointerId(index);startX=lastX=x;startY=lastY=y;pressTime=e.getEventTime();downKey=k;
        feedback(k,false);
        mayGlide=k.glide&&glideable&&!secret&&layer==ABC&&panel.isEmpty()&&cfg.yes("gesture");
        if(mayGlide){
            trace=new Glide.Trace();point(x,y);trail.rewind();trail.moveTo(x,y);
        }
        int delay=cfg.number("hold",330);
        if(k.action.equals("del"))delay=Math.max(290,delay);
        handler.postDelayed(hold,delay);
        invalidate();
    }
    private void move(float x,float y,long now){
        if(downKey==null)return;
        float dx=x-startX,dy=y-startY;
        if(alternates!=null){
            int col=Math.max(0,Math.min(altCols-1,(int)((x-altX)/altW)));
            int row=Math.max(0,Math.min(altRows-1,(int)((y-altY)/altH)));
            int pos=(altRows-1-row)*altCols+col;
            if(y<altY-35*dp||x<altX-28*dp||x>altX+altCols*altW+28*dp)pos=-1;
            if(pos>=alternates.length)pos=alternates.length-1;
            if(pos!=altIndex){altIndex=pos;invalidate();}
            return;
        }
        if(held)return;
        String code=downKey.action;
        if(code.equals("del")&&cfg.yes("scrub")&&!secret&&panel.isEmpty()){
            if(dx<-dp*16||sliding){
                sliding=true;handler.removeCallbacks(hold);swipeWords=Math.min(12,(int)((-dx+dp*3)/(dp*19)));
                swipeWords=Math.max(0,swipeWords);invalidate();
                return;
            }
        }
        if(code.equals("space")&&cfg.yes("cursor")&&panel.isEmpty()){
            if(sliding||Math.abs(dx)>dp*11){
                sliding=true;handler.removeCallbacks(hold);
                int count=(int)((x-lastX)/(dp*9.5f));
                if(count!=0){
                    send("cursor",""+count);lastX+=count*dp*9.5f;
                }
                invalidate();return;
            }
        }
        if(downKey.kind==CHIP
                &&(Math.abs(dx)>dp*35||Math.abs(dy)>dp*40)){
            sliding=true;handler.removeCallbacks(hold);return;
        }
        if(mayGlide){
            point(x,y);
            trail.lineTo(x,y);
            float displacement=(dx*dx+dy*dy)/(kw*kw);
            if(!gliding&&(displacement>1.42f||trace.length>3.25f)&&now-pressTime>25){
                gliding=true;handler.removeCallbacks(hold);
            }
            if(gliding){invalidate();return;}
        }
        if(!mayGlide&&Math.abs(dx)+Math.abs(dy)>dp*20&&!sliding){
            Key next=hit(x,y);
            if(next!=null&&next!=downKey&&next.kind==LETTER&&downKey.kind==LETTER){
                handler.removeCallbacks(hold);downKey=next;invalidate();
            }
        }
        lastX=x;lastY=y;
    }
    private void finish(float x,float y,long time){
        Key k=downKey;
        if(k==null){stopTouch();return;}
        float dx=x-startX,dy=y-startY;
        if(!held&&!sliding&&Math.abs(dx)+Math.abs(dy)>dp*10)move(x,y,time);
        if(alternates!=null){
            if(altIndex>=0){
                String value=alternates[altIndex];
                if(value.equals("⋮"))send("settings","");
                else if(value.equals("☺"))open("emoji");
                else if(k.action.equals("joiner"))type(value.equals("ZWJ")?"\u200d":"\u200c");
                else if(k.action.equals("glyph"))commitFace(value);
                else if(k.action.equals("enter"))send("line","");
                else type(value);
            }
        }else if(gliding&&trace!=null){
            point(x,y);
            if(host!=null)host.glide(trace);
        }else if(sliding){
            if(k.action.equals("del")&&swipeWords>0)send("scrub",""+swipeWords);
            else if(k.kind==CHIP&&!pending)open("candidates");
        }else if(!held&&y>=-dp*16){
            performClick();activate(k);
        }
        stopTouch();
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(previewOnly)return false;
        int i=e.getActionIndex();
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_POINTER_DOWN:
                if(pointer!=-1)finish(lastX,lastY,e.getEventTime());
                begin(e,i);break;
            case MotionEvent.ACTION_DOWN:begin(e,i);break;
            case MotionEvent.ACTION_MOVE:{
                int pi=e.findPointerIndex(pointer);
                if(pi<0)break;
                for(int j=0;j<e.getHistorySize();j++)move(e.getHistoricalX(pi,j),e.getHistoricalY(pi,j),e.getHistoricalEventTime(j));
                move(e.getX(pi),e.getY(pi),e.getEventTime());break;
            }
            case MotionEvent.ACTION_POINTER_UP:case MotionEvent.ACTION_UP:
                if(e.getPointerId(i)==pointer)finish(e.getX(i),e.getY(i),e.getEventTime());break;
            case MotionEvent.ACTION_CANCEL:stopTouch();break;
        }
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
    @Override protected void onDetachedFromWindow(){
        stopTouch();cancelTranslation();handler.removeCallbacksAndMessages(null);super.onDetachedFromWindow();
    }
    private void longPress(){
        Key k=downKey;
        if(k==null||sliding||gliding||!permitted(k))return;
        String command=k.action;
        held=true;
        if(localInput()&&(command.equals("space")||command.equals("lang")||command.equals("symbols")||command.equals("shift")||command.equals("enter"))){
            if(!panel.equals("find")&&!panel.equals("discordFind")&&!mediaFind()&&command.equals("enter"))type("\n");
            else held=false;
            return;
        }
        switch(command){
            case "space":case "lang":open("switch");break;
            case "del":case "left":case "right":case "up":case "down":repeat.run();break;
            case "shift":send("capsLock","");break;
            case "raw":send("teach",k.value);break;
            case "correct":case "word":case "predict":case "repick":case "spell":send("forget",k.value);break;
            case "proof":send("explain","");break;
            case "undo":send("redo","");break;
            case "enter":send("line","");break;
            case "tools":send("settings","");break;
            case "mic":if(!pending&&choices.size()>3)open("candidates");else held=false;break;
            case "symbols":open("edit");break;
            default:
                if(k.alts!=null&&k.alts.length>0)popup(k.alts);
                else {held=false;return;}
        }
        feedback(k,true);invalidate();
    }
    private void type(String text){
        if(localInput()){
            if(translating)cancelTranslation();
            if(mediaFind()||panel.equals("discordFind"))text=text.replaceAll("[\\p{Cc}\\s]+"," ");
            int max=mediaFind()||panel.equals("discordFind")?120:panel.equals("find")?40:panel.equals("translate")?1500:Clips.MAX_SAVED;
            if(search.length()+text.length()<=max)search+=text;
            searchShift=false;getFaces();refresh();
        }else send("type",text);
    }
    void commitFace(String glyph){
        if(emoji!=null&&!noData&&!secret&&!cfg.yes("incognito"))emoji.remember(glyph);
        if(panel.equals("find"))open("emoji");
        send("glyph",glyph);
    }
    private void send(String cmd,String value){if(host!=null)host.press(cmd,value);}
    private void activate(Key k){
        if(!permitted(k))return;
        String cmd=k.action,v=k.value;
        if(cmd.equals("draftBack")){goBack();return;}
        if(cmd.equals("googleTranslate")){externalTranslation();return;}
        if(cmd.equals("insertTranslation")&&!noData){String output=translated;open("");send("pasteText",output);return;}
        if(localInput()){
            if(translating&&(cmd.equals("lang")||cmd.equals("del")||cmd.equals("clearSearch")))cancelTranslation();
            if(cmd.equals("submitMedia")&&mediaFind()){mediaBrowse(panel.equals("stickerFind"),v);return;}
            if(cmd.equals("draftPaste")){if(!noData)type(clips.read(false));return;}
            if(cmd.equals("del")){
                if(!search.isEmpty())search=search.substring(0,search.length()-Writing.deleteUnits(search));
                getFaces();refresh();return;
            }else if(cmd.equals("enter")){if(panel.equals("find"))open("emoji");else finishDraft();return;}
            else if(cmd.equals("space")){type(" ");return;}
            else if(cmd.equals("shift")){searchShift=!searchShift;refresh();return;}
        }
        switch(cmd){
            case "type":type(v);return;
            case "joiner":type("\u200c");return;
            case "abc":
                if(panel.equals("voice"))send("stopVoice","");
                open("");return;
            case "bar":showTools=!showTools;refresh();return;
            case "tools":case "switch":case "emoji":case "gif":case "stickers":case "edit":case "clip":
            case "hand":case "height":case "theme":case "find":case "candidates":case "reply":case "translate":
                if((cmd.equals("clip")||cmd.equals("reply"))&&noData)return;
                open(cmd);return;
            case "globe":open("switch");return;
            case "clearSearch":search="";getFaces();refresh();return;
            case "glyph":commitFace(v);return;
            case "symbols":layer=layer==ABC?SYM:ABC;refresh();return;
            case "extra":layer=layer==SYM?EXTRA:SYM;refresh();return;
            case "number":cfg.set("number",!cfg.yes("number"));open("");return;
            case "shape":cfg.set("hand",Integer.parseInt(v));open("");return;
            case "wide":cfg.set("hand",0);resize();return;
            case "flip":cfg.set("hand",hand==1?2:1);resize();return;
            case "taller":case "shorter":case "resetHeight":
                cfg.set("height",cmd.equals("resetHeight")?100:Math.max(75,Math.min(135,cfg.number("height",100)+(cmd.equals("taller")?5:-5))));
                resize();return;
            case "chooseTheme":cfg.set("theme",Integer.parseInt(v));resize();send("colour","");return;
            case "chooseLang":open("");send(cmd,v);return;
            case "pasteText":if(panel.equals("reply"))open("");break;
            case "mic":if(noData)return;break;
        }
        if(panel.equals("candidates"))open("");
        showTools=false;send(cmd,v);
    }


    /** Virtual button tree keeps this custom canvas navigable via touch exploration. */
    private int focused=-1,hovered=-1;
    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider(){return previewOnly||clipboard!=null||expressions()!=null?null:nodes;}
    private void virtualEvent(int id,int what){
        if(a11y==null||!a11y.isEnabled()||getParent()==null||id<0||id>=keys.size())return;
        AccessibilityEvent e=AccessibilityEvent.obtain(what);
        e.setPackageName(getContext().getPackageName());e.setSource(this,id);
        e.setClassName("android.widget.Button");e.setContentDescription(keys.get(id).description());
        getParent().requestSendAccessibilityEvent(this,e);
    }
    @Override public boolean dispatchHoverEvent(MotionEvent e){
        if(clipboard!=null||expressions()!=null||a11y==null||!a11y.isTouchExplorationEnabled())return super.dispatchHoverEvent(e);
        int id=e.getAction()==MotionEvent.ACTION_HOVER_EXIT?-1:keys.indexOf(hit(e.getX(),e.getY()));
        if(id!=hovered){
            virtualEvent(hovered,AccessibilityEvent.TYPE_VIEW_HOVER_EXIT);
            hovered=id;virtualEvent(id,AccessibilityEvent.TYPE_VIEW_HOVER_ENTER);
        }
        return true;
    }
    private final class VirtualKeys extends AccessibilityNodeProvider {
        @Override public AccessibilityNodeInfo createAccessibilityNodeInfo(int id){
            if(id==HOST_VIEW_ID){
                AccessibilityNodeInfo root=AccessibilityNodeInfo.obtain(Board.this);
                onInitializeAccessibilityNodeInfo(root);
                for(int i=0;i<keys.size();i++)if(!keys.get(i).action.isEmpty())root.addChild(Board.this,i);
                return root;
            }
            if(id<0||id>=keys.size())return null;
            Key k=keys.get(id);
            AccessibilityNodeInfo node=AccessibilityNodeInfo.obtain();
            node.setSource(Board.this,id);node.setParent(Board.this);
            node.setPackageName(getContext().getPackageName());node.setClassName("android.widget.Button");
            node.setEnabled(permitted(k));node.setVisibleToUser(isShown());node.setFocusable(true);node.setClickable(true);
            node.setContentDescription(k.description());
            node.setSelected(k.selected);node.setAccessibilityFocused(id==focused);
            node.addAction(AccessibilityNodeInfo.ACTION_CLICK);
            node.addAction(id==focused?AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS:AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
            if(k.action.equals("space")||k.action.equals("lang")||k.action.equals("shift")||k.action.equals("raw"))
                node.addAction(AccessibilityNodeInfo.ACTION_LONG_CLICK);
            Rect bounds=new Rect();k.bounds.roundOut(bounds);node.setBoundsInParent(bounds);
            int[] coords=new int[2];getLocationOnScreen(coords);bounds.offset(coords[0],coords[1]);node.setBoundsInScreen(bounds);
            return node;
        }
        @Override public boolean performAction(int id,int action,Bundle args){
            if(id==HOST_VIEW_ID)return performAccessibilityAction(action,args);
            if(id<0||id>=keys.size())return false;
            Key k=keys.get(id);
            if(!permitted(k))return false;
            switch(action){
                case AccessibilityNodeInfo.ACTION_CLICK:
                    virtualEvent(id,AccessibilityEvent.TYPE_VIEW_CLICKED);feedback(k,false);activate(k);return true;
                case AccessibilityNodeInfo.ACTION_LONG_CLICK:
                    downKey=k;longPress();stopTouch();return true;
                case AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS:
                    focused=id;virtualEvent(id,AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);return true;
                case AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS:
                    focused=-1;virtualEvent(id,AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);return true;
            }
            return false;
        }
    }
}

