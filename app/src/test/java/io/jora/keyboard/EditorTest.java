package io.jora.keyboard;

import android.app.Activity;
import android.graphics.*;
import android.inputmethodservice.InputMethodService;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.io.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Uses the real Android composing-span and editable implementations with a synthetic editor. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk=30,qualifiers="w360dp-h752dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public final class EditorTest {
    private ServiceController<JoraService> controller;
    private JoraService ime;
    private Board keys;
    private Config cfg;
    private EditText input;
    private Connection connection;
    private int checks;
    private static final int PROSE=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    private static final int PASSWORD=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
    private final class Connection extends BaseInputConnection {
        int reads,mediaFlags;
        InputContentInfo lastMedia;
        boolean acceptMedia;
        @Override public boolean commitContent(InputContentInfo media,int flags,Bundle opts){
            lastMedia=media;mediaFlags=flags;return acceptMedia;
        }
        int submitted=-1;
        Connection(EditText e){super(e,true);}
        @Override public Editable getEditable(){return input.getText();}
        @Override public CharSequence getTextBeforeCursor(int length,int flags){
            reads++;return super.getTextBeforeCursor(length,flags);
        }
        @Override public boolean performEditorAction(int id){submitted=id;return true;}
    }
    @Before public void start() throws Exception {
        cfg=new Config(RuntimeEnvironment.getApplication());
        cfg.prefs.edit().clear().putBoolean("next",false).putBoolean("checkNeural",false).putBoolean("vibrate",false).apply();
        controller=Robolectric.buildService(JoraService.class).create();ime=controller.get();
        keys=(Board)((ImeFrame)ime.onCreateInputView()).getChildAt(0);
        input=new EditText(ime);connection=new Connection(input);
        ReflectionHelpers.setField(ime,"mStartedInputConnection",connection);
        ReflectionHelpers.setField(ime,"mInputConnection",connection);
        ReflectionHelpers.setField(ime,"mInputStarted",true);
        assertSame(connection,ime.getCurrentInputConnection());
        await("words");
    }
    @After public void end(){
        if(ime!=null){ime.onFinishInputView(true);ime.onFinishInput();controller.destroy();}
        System.out.println("Editor assertions: "+checks);
    }
    private void await(String name)throws Exception{
        ExecutorService executor=ReflectionHelpers.getField(ime,name);
        executor.submit(()->{}).get(40,TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
    }
    private void field(String text,int kind,int action){field(text,kind,action,"org.example.test");}
    private void field(String text,int kind,int action,String app){
        input.setText(text);input.setSelection(text.length());
        EditorInfo info=new EditorInfo();info.inputType=kind;info.packageName=app;
        info.initialSelStart=info.initialSelEnd=text.length();info.imeOptions=action;
        ReflectionHelpers.setField(ime,"mInputEditorInfo",info);
        connection.reads=0;
        ime.onStartInput(info,false);ime.onStartInputView(info,false);
        layout();
    }
    private void field(String text,int kind){field(text,kind,EditorInfo.IME_ACTION_NONE);}
    private void layout(){
        keys.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1504,View.MeasureSpec.AT_MOST));
        keys.layout(0,0,720,keys.getMeasuredHeight());
    }
    private void send(String cmd,String arg) {
        int old=input.getSelectionStart();
        ime.press(cmd,arg);
        updateSelection(old);
    }
    private void updateSelection(int old){
        Editable editable=input.getText();
        ime.onUpdateSelection(old,old,input.getSelectionStart(),input.getSelectionEnd(),
                BaseInputConnection.getComposingSpanStart(editable),BaseInputConnection.getComposingSpanEnd(editable));
    }
    private void key(String code){send(code,"");}
    private void type(String s){
        for(String c:Keys.chars(s))if(c.equals(" "))key("space");else send("type",c);
    }
    private void text(String expected){assertEquals(expected,input.getText().toString());checks++;}
    private void yes(boolean condition){assertTrue(condition);checks++;}
    private void tap(float x,float y){
        int old=input.getSelectionStart();long now=SystemClock.uptimeMillis();
        for(int a=0;a<2;a++){
            MotionEvent event=MotionEvent.obtain(now,now+10*a,a,x,y,0);
            keys.onTouchEvent(event);event.recycle();
        }
        updateSelection(old);layout();
    }
    @Test public void discordLinksArePlainDraftTextBoundToTheCurrentEditor(){
        DiscordApi.Face trophy=new DiscordApi.Face("940712966213496842","PepeTrophy",true);
        DiscordApi.Face still=new DiscordApi.Face("52","Waves",false);
        String exact="https://cdn.discordapp.com/emojis/940712966213496842.webp?size=48&animated=true";
        field("Nice ",PROSE,EditorInfo.IME_ACTION_SEND,"com.discord");type("sun");text("Nice sun");
        keys.open("discord");yes(keys.discordAllowed());yes(ime.insertDiscord(trophy));text("Nice sun"+exact);
        yes(connection.submitted==-1);yes(connection.lastMedia==null);
        yes("discord".equals(keys.panel()));yes(ime.insertDiscord(still));text("Nice sun"+exact+" "+still.link());
        ime.getCurrentInputEditorInfo().packageName="org.example.test";
        yes(!ime.insertDiscord(trophy));text("Nice sun"+exact+" "+still.link());
        field("Before HERE after",PROSE,EditorInfo.IME_ACTION_SEND,"com.discord");
        input.setSelection(7,11);keys.open("discord");yes(ime.insertDiscord(still));text("Before "+still.link()+" after");
        field("Same",PROSE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,EditorInfo.IME_ACTION_SEND,"com.discord");
        keys.open("discord");yes(ime.insertDiscord(still));text("Same"+still.link());
        cfg.set("incognito",true);yes(!ime.insertDiscord(still));cfg.set("incognito",false);
        field("Secret",PASSWORD,EditorInfo.IME_ACTION_DONE,"com.discord");
        yes(!keys.discordAllowed());yes(!ime.insertDiscord(trophy));text("Secret");
        field("Private",PROSE,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,"com.discord");
        yes(!keys.discordAllowed());yes(!ime.insertDiscord(trophy));text("Private");
        field("Other",PROSE);keys.open("discord");yes(keys.panel().isEmpty());yes(!ime.insertDiscord(still));text("Other");
    }
    @Test public void richContentIsScopedToActiveField()throws Exception{
        field("Nice ",PROSE);type("sun");text("Nice sun");
        yes(ime.reactionContext().equals("Nice sun"));
        EditorInfo info=ime.getCurrentInputEditorInfo();info.contentMimeTypes=new String[]{"image/gif"};
        TenorPage.Result card=new TenorPage.Result("42","Sunrise","https://tenor.com/view/sun-gif-42",
                "https://media.tenor.com/example/sun.gif",false,1);
        android.net.Uri source=android.net.Uri.parse("content://io.jora.keyboard.tenor/12345678901234567890123456789012.gif");
        TenorImages.Attachment file=new TenorImages.Attachment(source,"image/gif");
        yes(!ime.insertMedia(card,file));keys.open("gif");layout();
        yes(!ime.insertMedia(card,new TenorImages.Attachment(source,"image/webp")));
        yes(connection.lastMedia==null);connection.acceptMedia=true;
        yes(ime.insertMedia(card,file));text("Nice sun");
        yes(BaseInputConnection.getComposingSpanStart(input.getText())==-1);
        yes(connection.lastMedia.getContentUri().equals(source));
        yes(connection.lastMedia.getDescription().hasMimeType("image/gif"));
        yes(connection.lastMedia.getLinkUri().toString().equals(card.link));
        yes(connection.mediaFlags==InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION);
        connection.acceptMedia=false;yes(!ime.insertMedia(card,file));text("Nice sun");
        info.contentMimeTypes=null;yes(!ime.insertMedia(card,file));text("Nice sun");
        yes(ime.insertMedia(card,null));text("Nice sun"+card.link);
        connection.lastMedia=null;field("",PROSE);yes(!ime.insertMedia(card,null));text("");
        field("",PASSWORD);keys.open("gif");keys.open("stickers");keys.mediaSearch(true,"hello");
        yes(keys.panel().isEmpty());yes(ime.reactionContext().isEmpty());yes(connection.reads==0);
        field("",PROSE,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);keys.open("gif");yes(keys.panel().isEmpty());
        cfg.set("incognito",true);field("",PROSE);keys.open("stickers");yes(keys.panel().isEmpty());cfg.set("incognito",false);
        cfg.set("tenor",false);field("",PROSE);keys.open("gif");yes(keys.panel().isEmpty());yes(!ime.insertMedia(card,file));
        yes(connection.lastMedia==null);
    }
    @Test public void discordSearchDoesNotChangeTheDraftOrCarryOverToTenor(){
        field("Draft",PROSE,EditorInfo.IME_ACTION_SEND,"com.discord");
        keys.open("discord");keys.open("discordFind");layout();
        tap(36,176);tap(684,176);text("Draft");
        yes("qp".equals(ReflectionHelpers.getField(keys,"search")));
        tap(662,keys.getHeight()-52);yes("discord".equals(keys.panel()));
        yes("qp".equals(ReflectionHelpers.getField(keys,"discordTerm")));
        yes("".equals(ReflectionHelpers.getField(keys,"mediaTerm")));
        keys.open("discordFind");yes(keys.goBack());yes("discord".equals(keys.panel()));
        yes("qp".equals(ReflectionHelpers.getField(keys,"discordTerm")));
        yes(keys.goBack());yes("".equals(ReflectionHelpers.getField(keys,"discordTerm")));
        text("Draft");yes(connection.submitted==-1);
        keys.discordBrowse("শুভ");field("",PROSE);
        yes("".equals(ReflectionHelpers.getField(keys,"discordTerm")));yes(!keys.discordTab());
    }
    @Test public void mediaSearchStaysInTheIme()throws Exception{
        field("Keep this",PROSE);
        keys.mediaSearch(false,"");layout();yes(keys.panel().equals("gifFind"));
        // First and last letter of the top English row, followed by space and delete.
        tap(36,210);tap(684,210);text("Keep this");
        String typed=ReflectionHelpers.getField(keys,"search");
        yes(typed.equals("qp"));tap(374,keys.getHeight()-52);yes(((String)ReflectionHelpers.getField(keys,"search")).equals("qp "));
        tap(668,keys.getHeight()-160);yes(((String)ReflectionHelpers.getField(keys,"search")).equals("qp"));
        tap(659,keys.getHeight()-51);yes(keys.panel().equals("gif"));text("Keep this");
        yes("qp".equals(ReflectionHelpers.getField(keys,"mediaTerm")));
        keys.mediaSearch(true,"ধন্যবাদ");layout();yes(keys.panel().equals("stickerFind"));
        key("lang");layout();yes(keys.bn);tap(657,keys.getHeight()-52);
        yes("ধন্যবাদ".equals(ReflectionHelpers.getField(keys,"mediaTerm")));yes(keys.panel().equals("stickers"));
        text("Keep this");field("",PASSWORD);yes("".equals(ReflectionHelpers.getField(keys,"mediaTerm")));
        yes("".equals(ReflectionHelpers.getField(keys,"search")));
    }
    @Test public void compositionAndCorrection()throws Exception{
        field("",PROSE);yes(keys.upper);
        type("teh");text("teh");yes(BaseInputConnection.getComposingSpanStart(input.getText())==0);
        key("space");text("the ");key("del");text("teh");key("space");text("teh ");
        type("tomorow ");text("teh tomorrow ");
        type("world");key("space");key("space");text("teh tomorrow world. ");yes(keys.upper);
        key("del");text("teh tomorrow world ");
        field("Coffee ",PROSE);type("coluor");key("space");text("Coffee colour ");key("del");text("Coffee coluor");
        field("",PROSE);type("hell");send("word","hello");text("hello ");type("!");text("hello!");
        field("",PROSE);type("i ");text("I ");
        field("",PROSE);type("abc");send("raw","abc");text("abc ");
        field("Meet ",PROSE);type("teh");input.setSelection(0);updateSelection(8);
        type("Z");text("ZMeet teh");
        field("She go to school.",PROSE);shadowOf(Looper.getMainLooper()).idleFor(300,TimeUnit.MILLISECONDS);
        await("proof");key("proof");text("She goes to school.");key("restore");text("She go to school.");
        field("",PROSE,EditorInfo.IME_ACTION_SEARCH);type("search");key("enter");
        yes(connection.submitted==EditorInfo.IME_ACTION_SEARCH);text("search");
    }
    @Test public void languageAndPrivacy()throws Exception{
        field("",PROSE);key("lang");layout();yes(keys.bn&&!keys.upper);
        type("বাংলাদশ ");text("বাংলাদেশ ");key("del");text("বাংলাদশ");
        field("",PROSE);yes(keys.bn);type("আমি ");text("আমি ");
        field("আপনি কেমন আছো?",PROSE);shadowOf(Looper.getMainLooper()).idleFor(300,TimeUnit.MILLISECONDS);
        await("proof");key("proof");text("আপনি কেমন আছেন?");
        field("",PASSWORD);yes(keys.secret&&keys.privateMode&&!keys.bn);type("teh ");text("teh ");yes(connection.reads==0);
        field("",PROSE);yes(keys.bn&&!keys.secret);key("lang");layout();
        field("",InputType.TYPE_CLASS_NUMBER);yes(keys.input==Board.NUMBER&&!keys.glideable);
        field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        type("teh ");text("teh ");yes(!keys.upper&&keys.email);
        field("",PROSE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);type("teh ");text("teh ");
        field("",PROSE,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);yes(keys.noData);
        cfg.set("mode/org.example.test",1);field("",PROSE);type("dont ");text("dont ");
        cfg.set("mode/org.example.test",2);field("",PROSE);yes(keys.privateMode);type("teh ");text("teh ");
    }
    @Test public void physicalKeysAndDeletion()throws Exception{
        field("",PROSE);
        yes(keys.getHeight()==510);
        tap(325,146);tap(182,146);tap(397,254);text("Teh");tap(400,468);text("The ");
        tap(664,360);text("Teh");key("del");text("Te");
        field("Thank you ",PROSE);send("scrub","1");text("Thank ");key("restore");text("Thank you ");
        field("a👨‍👩‍👧‍👦",PROSE);key("del");text("a");
        field("abc",PROSE);send("cursor","-1");type("x");text("abxc");
        field("",PROSE);key("lang");layout();yes(keys.getHeight()==568);
        tap(109,135);tap(324,350);tap(181,135);text("আমি");
        field("",PROSE);
        tap(38,222);tap(109,135);text("কা");
        key("del");text("ক");key("del");text("");
        cfg.set("number",true);keys.resize();layout();
        yes(keys.getHeight()>568);
        field("",PROSE);keys.open("gif");layout();yes(keys.panel().equals("gif"));
        keys.open("stickers");layout();yes(keys.panel().equals("stickers"));
    }
    @SuppressWarnings("unchecked")
    private List<Board.Choice> showing(){return ReflectionHelpers.getField(keys,"choices");}
    @Test public void stableSuggestionsWithSlowWorkers()throws Exception{
        field("",PROSE);
        type("te");await("words");text("te");
        yes(showing().size()>=3);
        String old=showing().get(1).label;
        CountDownLatch gate=new CountDownLatch(1);
        ExecutorService executor=ReflectionHelpers.getField(ime,"words");
        executor.execute(()->{try{gate.await(20,TimeUnit.SECONDS);}catch(InterruptedException ignored){}});
        try{
            type("h");
            yes(showing().size()==3);yes(showing().get(0).label.equals("teh"));
            yes(showing().get(1).label.equals(old));
            tap(357,45);text("teh");
            key("del");type("mp");yes(showing().size()==3);
        }finally{gate.countDown();}
        await("words");text("temp");yes(showing().get(0).label.equals("temp"));
        field("",PASSWORD);yes(showing().isEmpty());yes(connection.reads==0);
        cfg.set("next",true);field("",PROSE);key("lang");layout();type("আমি");
        await("words");yes(!showing().isEmpty());
        CountDownLatch contextGate=new CountDownLatch(1);
        ExecutorService context=ReflectionHelpers.getField(ime,"contextWorker");
        context.execute(()->{try{contextGate.await(20,TimeUnit.SECONDS);}catch(InterruptedException ignored){}});
        try{
            key("space");yes(!showing().isEmpty());tap(180,45);text("আমি ");
            type("ব");yes(showing().get(0).label.equals("ব"));
        }finally{contextGate.countDown();}
        await("contextWorker");await("words");
        text("আমি ব");yes(showing().get(0).label.equals("ব"));
        keys.beginPrediction("");
        keys.finishPrediction(Collections.emptyList(),false);
        shadowOf(Looper.getMainLooper()).idleFor(60,TimeUnit.MILLISECONDS);
        yes(!showing().isEmpty());
        keys.beginPrediction("বা");
        shadowOf(Looper.getMainLooper()).idleFor(80,TimeUnit.MILLISECONDS);
        yes(showing().get(0).label.equals("বা"));
        keys.clearSession();yes(showing().isEmpty());
    }
    @Test public void editingInsideKeyboard()throws Exception{
        field("Keep this.",PROSE);keys.open("clipAdd");layout();
        tap(40,145);tap(110,145);tap(662,345);
        text("Keep this.");tap(658,442);text("Keep this.");
        yes(keys.panel().equals("clip"));
        Clips clips=ReflectionHelpers.getField(ime,"clips");
        yes(clips.recent().stream().anyMatch(e->e.pinned&&e.text.equals("q")));
        keys.closePanel();clips.clear();
        keys.open("translate");layout();tap(39,145);text("Keep this.");
        yes(keys.goBack());text("Keep this.");
        field("",PROSE);key("lang");layout();
        tap(496,506);text("\u200c");
        key("del");text("");
    }
    @Test public void personalWords(){
        Personal data=new Personal(cfg);
        data.save("Teh","");data.save("London","লন্ডন");data.save("On my way","omw");
        yes(data.protects("teh")&&data.protects("লন্ডন"));
        yes(data.hints("omw","",false).contains("On my way"));
        yes(data.hints("লন্ডন","",true).contains("London"));
        field("",PROSE);type("teh ");text("teh ");
        cfg.set("learn",true);
        data.learn("good","morning");data.learn("good","morning");
        yes(data.hints("","Good",false).contains("morning"));
        data.forget("morning");yes(!data.hints("","Good",false).contains("morning"));
        data.forbid("abc","one");yes(data.forbidden("ABC","one"));
    }
}
