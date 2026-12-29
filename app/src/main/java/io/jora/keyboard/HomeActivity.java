package io.jora.keyboard;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.util.TypedValue;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import static io.jora.keyboard.Studio.*;

/** Jora Studio. Small, native, dependency-free companion with hand-drawn controls. */
public final class HomeActivity extends Activity {
    private static final int MATCH=-1,WRAP=-2;
    private static final int CONTACTS=7,MIC=8;
    private Config cfg;
    private Personal personal;
    private Studio art;
    private ScrollView scroll;
    private LinearLayout sheet;
    private TextView status,notice;
    private Board sample;
    private String page="home",typed="",returnTo="home",confirm="";
    private EditText trial;
    private Runnable discordListener;
    private boolean enabled,active,started;
    private int homeScroll;
    private final Map<String,Integer> position=new HashMap<>();
    private final LinkedHashMap<String,String> titles=new LinkedHashMap<>();
    private int u(float dim){return art.px(dim);}
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        art=new Studio(this);cfg=new Config(this);personal=new Personal(cfg);
        titles.put("appearance","Appearance");titles.put("languages","Languages");
        titles.put("typing","Typing & suggestions");titles.put("feedback","Touch & gestures");
        titles.put("privacy","Privacy & data");titles.put("dictionary","My dictionary");
        titles.put("voice","Voice typing");titles.put("apps","App preferences");
        titles.put("help","Using Jora");titles.put("setup","Keyboard setup");
        titles.put("discord","Discord emoji");
        titles.put("about","About Jora");titles.put("practice","Typing pad");
        String target=getIntent().getStringExtra("page");
        if(saved!=null)target=saved.getString("page");
        if(titles.containsKey(target))page=target;
        getWindow().setStatusBarColor(PAPER);getWindow().setNavigationBarColor(PAPER);
        View decor=getWindow().getDecorView();
        decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        FrameLayout stage=new FrameLayout(this);stage.setBackgroundColor(PAPER);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            stage.setOnApplyWindowInsetsListener((v,insets)->{
                Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(safe.left,safe.top,safe.right,safe.bottom);return insets;
            });
        }
        scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setFillViewport(true);
        int width=Math.min(getResources().getDisplayMetrics().widthPixels,u(680));
        stage.addView(scroll,new FrameLayout.LayoutParams(width,MATCH,Gravity.CENTER_HORIZONTAL));
        sheet=column();sheet.setPadding(u(21),u(18),u(21),u(36));
        sheet.setFocusable(true);sheet.setFocusableInTouchMode(true);
        scroll.addView(sheet,new ScrollView.LayoutParams(MATCH,WRAP));
        setContentView(stage);
        render(false);
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);
        String route=intent.getStringExtra("page");if(route!=null)go(titles.containsKey(route)?route:"home");
    }
    @Override protected void onSaveInstanceState(Bundle out){out.putString("page",page);super.onSaveInstanceState(out);}
    @Override protected void onResume(){
        super.onResume();
        if(started)refreshStatus();started=true;
    }
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);if(focus&&cfg!=null&&started)refreshStatus();
    }
    private void refreshStatus(){
        if(active!=cfg.active()||enabled!=cfg.enabled()){
            if(page.equals("setup")&&cfg.active())page="home";
            render(false);
        }
    }
    @Override public void onBackPressed(){
        if(!page.equals("home"))go(returnTo);
        else super.onBackPressed();
    }
    private void hideKeyboard(){
        if(getCurrentFocus()!=null)getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getCurrentFocus().getWindowToken(),0);
    }
    private void go(String destination){
        if(!page.equals(destination)){
            position.put(page,scroll.getScrollY());
            returnTo=destination.equals("practice")&&page.equals("help")?"help":"home";
            hideKeyboard();
        }
        page=destination;confirm="";render(true);
    }
    private void redraw(){
        position.put(page,scroll.getScrollY());render(false);
    }
    private void unwatchDiscord(){
        if(discordListener==null)return;
        DiscordLibrary.get(this).remove(discordListener);
        discordListener=null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }
    @Override protected void onDestroy(){unwatchDiscord();super.onDestroy();}
    private void render(boolean animate){
        unwatchDiscord();
        if(trial!=null)typed=trial.getText().toString();
        trial=null;sample=null;notice=null;status=null;
        sheet.removeAllViews();sheet.requestFocus();
        enabled=cfg.enabled();active=cfg.active();
        if(!page.equals("home"))top(titles.get(page));
        switch(page){
            case "home":home();break;
            case "setup":setup(true);break;
            case "typing":typing();break;
            case "languages":languages();break;
            case "appearance":appearance();break;
            case "feedback":feedback();break;
            case "voice":voice();break;
            case "dictionary":dictionary();break;
            case "privacy":privacy();break;
            case "discord":discord();break;
            case "apps":apps();break;
            case "help":help();break;
            case "about":about();break;
            case "practice":practice();break;
        }
        sheet.requestFocus();
        int y=position.containsKey(page)?position.get(page):0;
        scroll.post(()->scroll.scrollTo(0,y));
        if(animate){
            sheet.setTranslationY(u(5));sheet.setAlpha(.84f);
            sheet.animate().translationY(0).alpha(1f).setDuration(140).start();
        }
    }
    private LinearLayout column(){
        LinearLayout block=new LinearLayout(this);block.setOrientation(LinearLayout.VERTICAL);return block;
    }
    private LinearLayout line(){
        LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);return bar;
    }
    private void pad(View v,int h,int t,int b){v.setPadding(u(h),u(t),u(h),u(b));}
    private void add(View v){sheet.addView(v,MATCH,WRAP);}
    private void space(int size){sheet.addView(new Space(this),MATCH,u(size));}
    private void gap(LinearLayout parent,int size){parent.addView(new Space(this),u(size),1);}
    private void grow(LinearLayout parent,View v){parent.addView(v,new LinearLayout.LayoutParams(0,WRAP,1));}
    private TextView type(String text,float size,Typeface face,int colour){
        TextView t=new TextView(this);
        t.setTypeface(face);t.setIncludeFontPadding(false);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP,size);t.setLineSpacing(0,1.07f);t.setTextColor(colour);
        t.setText(text);t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        return t;
    }
    private TextView copy(String s){
        TextView text=type(s,14,art.body,MUTED);
        text.setLineSpacing(u(2),1.12f);return text;
    }
    private void intro(String text){
        TextView t=copy(text);pad(t,0,0,9);add(t);
    }
    private void lineRule(){
        View v=new View(this);v.setBackgroundColor(LINE);
        sheet.addView(v,MATCH,Math.max(1,Math.round(art.d*.65f)));
    }
    private void bind(View v,Runnable action) {
        v.setFocusable(true);
        v.setOnClickListener(q->action.run());
    }
    private void top(String title){
        LinearLayout row=line();
        Studio.Icon back=art.new Icon("back",22,INK);
        back.setBackground(art.tactile(0xffedeae2,BLUSH,15,0));back.setContentDescription("Back");
        bind(back,()->go(returnTo));row.addView(back,u(43),u(43));gap(row,13);
        TextView name=type(title,26,art.display,INK);name.setLetterSpacing(-.045f);
        if(Build.VERSION.SDK_INT>=28)name.setAccessibilityHeading(true);
        grow(row,name);add(row);space(20);
    }
    private void section(String label){
        space(21);
        TextView h=type(label.toUpperCase(Locale.UK),11,art.strong,RUST);
        h.setLetterSpacing(.13f);pad(h,0,0,9);
        if(Build.VERSION.SDK_INT>=28)h.setAccessibilityHeading(true);
        add(h);lineRule();
    }
    private void note(String text){
        TextView t=copy(text);pad(t,0,11,4);add(t);
    }
    private TextView action(String text,boolean primary,Runnable run){
        TextView b=type(text,15.5f,art.strong,primary?PAPER:INK);
        b.setMinHeight(u(51));pad(b,16,11,11);b.setGravity(Gravity.CENTER);
        b.setBackground(art.tactile(primary?INK:0xffefece4,primary?0xff414269:0xffe3dfd5,15,0));
        bind(b,run);return b;
    }
    private void button(String text,boolean primary,Runnable run){
        space(10);add(action(text,primary,run));
    }
    private void item(String icon,int tint,String title,String detail,Runnable open){
        LinearLayout row=line();
        row.setMinimumHeight(u(68));row.setBackground(art.tactile(Color.TRANSPARENT,0xffefebe4,14,0));pad(row,0,11,11);
        Studio.Icon mark=art.new Icon(icon,21,INK);mark.setBackground(art.paper(tint,13,0));
        row.addView(mark,u(40),u(40));gap(row,13);
        LinearLayout words=column();
        TextView label=type(title,16,art.strong,INK);words.addView(label);
        if(detail!=null&&!detail.isEmpty()){
            TextView text=type(detail,13,art.body,MUTED);pad(text,0,3,0);words.addView(text);
        }
        grow(row,words);gap(row,5);
        row.addView(art.new Icon("chev",18,MUTED),u(22),u(32));
        bind(row,open);add(row);lineRule();
    }
    private void nav(String id,String icon,int tint,String subtitle){item(icon,tint,titles.get(id),subtitle,()->go(id));}
    private void toggle(String key,String title,String info){
        toggle(key,title,info,cfg.yes(key),null);
    }
    private void toggle(String key,String title,String info,boolean checked,Runnable special){
        LinearLayout row=line();row.setMinimumHeight(u(60));pad(row,0,12,12);
        row.setBackground(art.tactile(Color.TRANSPARENT,0xffefebe4,15,0));
        LinearLayout words=column();words.addView(type(title,16,art.strong,INK));
        if(info!=null&&!info.isEmpty()){
            TextView text=type(info,13,art.body,MUTED);text.setLineSpacing(0,1.17f);pad(text,0,4,0);words.addView(text);
        }
        grow(row,words);gap(row,12);
        Studio.Toggle toggle=art.new Toggle(checked);
        row.addView(toggle,u(44),u(34));row.setSelected(checked);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo node){
                super.onInitializeAccessibilityNodeInfo(host,node);node.setCheckable(true);node.setChecked(host.isSelected());
                node.setClassName("android.widget.Switch");node.setContentDescription(title+(info==null?"":" "+info));
            }
        });
        bind(row,()->{
            if(special!=null){special.run();return;}
            boolean on=!cfg.yes(key);cfg.set(key,on);toggle.change(on);row.setSelected(on);
            if(sample!=null)sample.resize();
        });
        add(row);lineRule();
    }
    private void stepper(String title,String setting,int initial,int min,int max,int step,String unit){
        LinearLayout row=line();row.setMinimumHeight(u(68));pad(row,0,9,9);
        grow(row,type(title,15.5f,art.strong,INK));
        Studio.Icon minus=art.new Icon("minus",17,INK),plus=art.new Icon("plus",17,INK);
        for(View v:new View[]{minus,plus})v.setBackground(art.tactile(0xffece8df,BLUSH,13,0));
        minus.setContentDescription("Decrease "+title);plus.setContentDescription("Increase "+title);
        row.addView(minus,u(38),u(39));TextView value=type("",14,art.strong,INK);value.setGravity(Gravity.CENTER);
        row.addView(value,u(74),WRAP);row.addView(plus,u(38),u(39));
        Runnable paint=()->{
            int amount=cfg.number(setting,initial);
            value.setText(amount==0&&setting.equals("strength")?"System":amount+unit);
            minus.setAlpha(amount==min?.36f:1);plus.setAlpha(amount==max?.36f:1);
            if(sample!=null)sample.resize();
        };
        paint.run();
        bind(minus,()->{cfg.set(setting,Math.max(min,cfg.number(setting,initial)-step));paint.run();});
        bind(plus,()->{cfg.set(setting,Math.min(max,cfg.number(setting,initial)+step));paint.run();});
        add(row);lineRule();
    }
    private void select(String key,String[] options,int initial){
        LinearLayout row=line();
        for(int j=0;j<options.length;j++){
            int i=j;if(i>0)gap(row,5);
            boolean chosen=cfg.number(key,initial)==i;
            TextView button=type(options[i],13,art.strong,chosen?PAPER:INK);button.setGravity(Gravity.CENTER);
            button.setMinHeight(u(44));pad(button,3,7,7);button.setSelected(chosen);
            button.setBackground(art.tactile(chosen?INK:0xffeeebe4,chosen?0xff3a3a60:BLUSH,12,0));
            bind(button,()->{cfg.set(key,i);redraw();});grow(row,button);
        }
        space(12);add(row);space(6);
    }
    private void message(String text){
        if(notice!=null){notice.setText(text);notice.setVisibility(View.VISIBLE);notice.announceForAccessibility(text);}
        else Toast.makeText(this,text,Toast.LENGTH_SHORT).show();
    }
    private void messageArea(){
        notice=type("",14,art.strong,RUST);pad(notice,0,10,4);notice.setVisibility(View.GONE);add(notice);
    }
    private void start(Intent intent){
        try{startActivity(intent);}catch(RuntimeException e){message("This device doesn't offer that screen.");}
    }


    private void home(){
        LinearLayout brand=line();
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.jora);
        brand.addView(logo,u(38),u(38));gap(brand,9);
        TextView word=type("Jora",31,art.display,INK);word.setLetterSpacing(-.045f);grow(brand,word);
        status=type(active?"●  Active":enabled?"●  Enabled":"Set up  →",12,art.strong,active?OLIVE:INK);
        status.setBackground(art.tactile(active?MINT:BUTTER,BLUSH,18,0));pad(status,13,8,8);
        bind(status,()->go("setup"));brand.addView(status);add(brand);space(19);
        Studio.PairPrint print=art.new PairPrint();
        sheet.addView(print,MATCH,u(getResources().getConfiguration().orientation==2?130:157));
        space(14);
        if(!active)setup(false);else{
            compactPad();
            section("Your keyboard");
            nav("languages","globe",BUTTER,"English (UK)  ·  বাংলা (বাংলাদেশ)");
            nav("typing","checkText",BLUSH,"Corrections, grammar and predictions");
            nav("appearance","theme",ICE,Config.THEMES[cfg.number("theme",2)]+"  ·  "+cfg.number("height",100)+"% height");
            nav("feedback","gesture",MINT,"Glide, haptics and long press");
        }
        if(!active){
            section("Customise");
            nav("languages","globe",BUTTER,"English (UK)  ·  বাংলা (বাংলাদেশ)");
            nav("typing","checkText",BLUSH,"Correction, grammar and suggestions");
            nav("appearance","theme",ICE,"Colours, size and key layout");
            nav("feedback","gesture",MINT,"Glide, haptics and long press");
        }
        section("Personal");
        nav("dictionary","book",ICE,"Words, shortcuts and names");
        nav("discord","discord",0xffdedffe,"Custom emoji from your servers");
        nav("privacy","privacy",MINT,"Learning, contacts and clipboard");
        nav("voice","mic",BUTTER,"Speech recognition");
        nav("apps","prefs",BLUSH,"Set typing preferences for each app");
        section("Explore");
        nav("practice","keyboard",BUTTER,"Try different text fields");
        nav("help","info",MINT,"Shortcuts and gestures");
        space(16);
        TextView footer=type("About Jora    ↗",13,art.strong,MUTED);
        pad(footer,0,9,9);footer.setGravity(Gravity.CENTER);bind(footer,()->go("about"));add(footer);
    }
    private void setup(boolean full){
        if(!full){
            space(3);
            LinearLayout row=line();
            TextView title=type(enabled?"Choose Jora":"Make Jora your keyboard",22,art.display,INK);
            title.setLetterSpacing(-.036f);grow(row,title);
            TextView progress=type(enabled?"2 / 2":"1 / 2",13,art.strong,RUST);
            row.addView(progress);add(row);space(6);
            add(copy(enabled?"Select Jora in the Android keyboard picker.":"Switch on Jora in Android’s keyboard list, then come back here."));
            if(enabled)button("Choose keyboard  →",true,this::picker);
            else button("Enable Jora  →",true,this::enable);
            return;
        }
        intro("Keep both keyboards installed. You can switch back with the Android keyboard picker.");
        section("System keyboard");
        item(enabled?"check":"keyboard",enabled?MINT:BLUSH,"1    Enable Jora",enabled?"Enabled":"Open the Android keyboard list",this::enable);
        item(active?"check":"globe",active?MINT:BUTTER,"2    Choose keyboard",active?"Jora is active":"Open the keyboard picker",enabled?this::picker:this::enable);
        if(active){space(16);compactPad();}
        section("Optional");
        item("checkText",ICE,"Android spell checker","Use Jora in apps that support spell checking",this::spelling);
    }
    private void picker(){getSystemService(InputMethodManager.class).showInputMethodPicker();}
    private void enable(){start(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));}
    private void spelling(){
        Intent i=new Intent("android.settings.TEXT_SERVICES_SETTINGS");
        try{startActivity(i);}catch(ActivityNotFoundException e){start(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));}
    }
    private EditText field(String hint,int type,int lines){
        EditText input;
        if(lines==9&&page.equals("practice"))input=new MediaPad(this);
        else if(page.equals("discord"))input=new EditText(this){
            @Override public boolean onTextContextMenuItem(int id){
                boolean ok=super.onTextContextMenuItem(id);
                if(ok&&(id==android.R.id.paste||id==android.R.id.pasteAsPlainText))
                    new Clips(cfg,()->{}).excludePaste();
                return ok;
            }
        };
        else input=new EditText(this);
        input.setInputType(type);input.setHint(hint);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP,16);input.setTextColor(INK);input.setHintTextColor(MUTED);
        input.setTypeface(art.body);input.setHighlightColor(0x77ffad91);input.setLineSpacing(u(2),1.11f);
        input.setSingleLine(lines==1);input.setMinLines(1);input.setMaxLines(lines);
        input.setMinHeight(u(52));input.setSaveEnabled(false);input.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        input.setBackground(art.paper(0xfffffefa,15,LINE));pad(input,15,12,12);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return input;
    }
    private EditText padField(String hint,int maxLines){
        EditText edit=field(hint,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_AUTO_CORRECT|
                InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,maxLines);
        edit.setImeOptions(EditorInfo.IME_FLAG_NO_ENTER_ACTION);edit.setText(typed);edit.setSelection(typed.length());
        trial=edit;return edit;
    }
    private void compactPad(){
        LinearLayout pad=line();pad.setMinimumHeight(u(57));
        pad.setBackground(art.paper(0xfffffefa,16,0xffd8d4ca));
        gap(pad,14);pad.addView(art.new Icon("pen",20,RUST),u(23),u(39));
        EditText input=padField("Try typing here",4);
        input.setBackground(null);pad(input,11,12,12);
        grow(pad,input);
        Studio.Icon clear=art.new Icon("close",17,MUTED);
        clear.setContentDescription("Clear text");bind(clear,()->input.setText(""));
        clear.setVisibility(input.length()==0?View.GONE:View.VISIBLE);
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int begin,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){clear.setVisibility(s.length()==0?View.GONE:View.VISIBLE);}
            public void afterTextChanged(Editable e){}
        });
        pad.addView(clear,u(43),u(46));add(pad);
    }
    private void practice(){
        if(!active)setup(false);
        section("Free writing");
        EditText input=padField("Type in English or বাংলা…",9);
        input.setMinHeight(u(119));input.setGravity(Gravity.TOP|Gravity.START);space(12);add(input);
        if(input instanceof MediaPad){
            MediaPad pad=(MediaPad)input;
            sheet.addView(pad.preview(),new LinearLayout.LayoutParams(MATCH,u(130)));
        }
        button("Clear text",false,()->{input.setText("");if(input instanceof MediaPad)((MediaPad)input).clearMedia();});
        note("Try “teh ” or “বাংলাদশ ” with a space. Press backspace straight away to keep what you typed.");
        if(cfg.yes("tenor"))note("Try a GIF or sticker here. Tap the picture to remove it.");
        section("Other fields");
        space(10);add(field("Search",InputType.TYPE_CLASS_TEXT,1));
        ((EditText)sheet.getChildAt(sheet.getChildCount()-1)).setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        space(10);add(field("Email address",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,1));
        space(10);add(field("Web address",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI,1));
        space(10);add(field("Phone number",InputType.TYPE_CLASS_PHONE,1));
        space(10);add(field("Signed decimal",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_SIGNED|InputType.TYPE_NUMBER_FLAG_DECIMAL,1));
        space(10);add(field("Try a made-up password",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,1));
        note("Text on this pad stays in memory until you close the activity. Keyboard learning follows your privacy settings.");
    }
    private void typing(){
        section("Suggestions");
        toggle("strip","Suggestion strip","Show suggestions and the toolbar above the keys.");
        toggle("words","Word suggestions","Offer completions and spelling alternatives as you type.");
        toggle("next","Next-word suggestions","Use the previous words in this sentence.");
        toggle("emoji","Emoji suggestions","Offer a matching emoji alongside a word.");
        section("Corrections");
        toggle("auto","Auto-correction","Replace likely typos on a space or punctuation.");
        toggle("undo","Undo with backspace","Restore the original word after a correction.");
        toggle("caps","Auto-capitalisation","Start English sentences with a capital.");
        toggle("spell","Spell check","Mark possible misspellings on the suggestion strip.");
        toggle("grammar","Grammar check","Suggest an edit after a pause. Tap to apply it.");
        toggle("checkNeural","English grammar model","Run an extra on-device check after the rules. Experimental.");
        item("checkText",ICE,"System spell checker","Choose Jora in Android’s spell checker settings",this::spelling);
        section("Spacing");
        toggle("smartSpace","Space after a suggestion","Remove the automatic space before punctuation.");
        toggle("period","Double-space full stop","Use . in English and । in বাংলা.");
        toggle("autoSymbols","Return to letters","Switch back after a space or sentence ending.");
        section("Personal suggestions");
        contacts();
        toggle("replies","Replies to copied text","Show Replies in Tools. Open it after copying a message.");
    }
    private void languages(){
        intro("Two layouts are built in. Tap the globe to switch, or hold the spacebar to pick a layout.");
        section("Current layout");
        item(cfg.bn()?"keyboard":"check",cfg.bn()?ICE:MINT,"English (UK)","QWERTY",()->{cfg.set("bn",false);redraw();});
        item(cfg.bn()?"check":"keyboard",cfg.bn()?MINT:BUTTER,"বাংলা (বাংলাদেশ)","বাংলা",()->{cfg.set("bn",true);redraw();});
        space(12);compactPad();
        section("Language keys");
        toggle("languageKey","Language switch key","Keep the globe next to the spacebar.");
        toggle("dependents","Contextual vowel signs","After ক, the আ key becomes া. Hold for the other form.");
        toggle("normalise","Normalise Bangla input","Use Unicode NFC for equivalent letter forms.");
        note("Hold ক for ক্ষ, ক্র and more. Hold ্ for ং, ঁ and ঃ. Use the hasant ্ between consonants to form a conjunct. Tap the split arrows for a non-joiner, or hold for a joiner.");
    }
    private void appearance(){
        sample=new Board(this,cfg,null,null);
        sample.upper=!cfg.bn();
        add(sample);
        button("Use classic layout",false,()->{
            cfg.prefs.edit().putInt("theme",2).putInt("height",100).putInt("hand",0)
                    .putBoolean("emojiKey",false).putBoolean("longSymbols",false).putBoolean("number",false)
                    .putBoolean("borders",true).putBoolean("languageKey",true).putBoolean("strip",true).apply();
            redraw();
        });
        section("Keyboard colours");
        for(int j=0;j<2;j++){
            LinearLayout colours=line();space(12);
            for(int i=0;i<3;i++){
                int id=3*j+i;boolean chosen=cfg.number("theme",2)==id;
                if(i>0)gap(colours,9);
                LinearLayout card=column();
                card.setBackground(art.tactile(chosen?INK:0xffeeebe4,0xffbdbea9,14,0));
                pad(card,6,6,9);
                card.addView(art.new Badge(Board.paletteAt(cfg,id)),MATCH,u(46));
                TextView caption=type(Config.THEMES[id],12,art.strong,chosen?PAPER:INK);
                caption.setGravity(Gravity.CENTER);pad(caption,0,7,0);card.addView(caption);
                card.setSelected(chosen);
                bind(card,()->{cfg.set("theme",id);redraw();});grow(colours,card);
            }
            add(colours);
        }
        section("Keyboard shape");
        stepper("Height","height",100,75,135,5,"%");
        select("hand",Config.HAND,0);
        section("Keys");
        toggle("borders","Key borders","Draw individual key backgrounds.");
        toggle("number","Number row","Always show digits above the letters.");
        toggle("emojiKey","Emoji key","Give emoji a separate key. Otherwise hold the comma.");
        toggle("longSymbols","Symbol hints","Show extra symbols on English letter keys.");
    }
    private void feedback(){
        section("Gestures");
        toggle("gesture","Glide typing","Slide from letter to letter without lifting a finger.");
        toggle("trail","Show glide trail","Draw the path while your finger is moving.");
        toggle("cursor","Spacebar cursor","Slide left or right on space to move the caret.");
        toggle("scrub","Swipe to delete","Drag left from backspace and release to delete words.");
        section("Touch");
        toggle("preview","Key previews","Show a larger letter above your touch.");
        stepper("Long press","hold",330,180,780,30," ms");
        toggle("vibrate","Haptic feedback","Feel each key press.");
        stepper("Vibration length","strength",0,0,50,2," ms");
        toggle("sound","Key sounds","Use the device’s key tones in normal ring mode.");
        stepper("Volume","volume",35,0,100,5,"%");
    }


    private void contacts(){
        toggle("contacts","Suggest contacts","Look up names locally after two letters.",cfg.contacts(),()->{
            if(cfg.contacts())cfg.set("contacts",false);
            else if(cfg.granted(Manifest.permission.READ_CONTACTS))cfg.set("contacts",true);
            else{requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},CONTACTS);return;}
            redraw();
        });
    }
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] result){
        super.onRequestPermissionsResult(requestCode,permissions,result);
        boolean ok=result.length>0&&result[0]==PackageManager.PERMISSION_GRANTED;
        if(requestCode==CONTACTS)cfg.set("contacts",ok);
        redraw();
        if(!ok)message("Permission is off. You can change it in Android app settings.");
    }
    private void permissionScreen(){
        start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
    }
    private void voice(){
        boolean enabled=cfg.granted(Manifest.permission.RECORD_AUDIO);
        intro("Tap the microphone above the keys to dictate in the current language. Jora sends the final transcript to your text field.");
        section("Speech service");
        item("mic",enabled?MINT:BUTTER,enabled?"Microphone allowed":"Allow microphone",
                enabled?"Manage Android permissions":"Required only for voice typing",()->{
            if(enabled)permissionScreen();
            else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC);
        });
        toggle("offlineVoice","Require on-device speech","Use only recognisers Android identifies as on-device. Requires Android 12 or later.");
        note("Jora prefers an on-device recogniser. If this option is off, Android may use a network speech service. Support for English (UK) and বাংলা depends on your installed speech packs.");
        messageArea();
        button("Open Android app settings",false,this::permissionScreen);
        if(active){space(16);compactPad();}
    }
    private void dictionary(){
        intro("Add words you want to keep, or a phrase with a shortcut. Pair English and Bangla forms to suggest both spellings of a name.");
        EditText term=field("Word or phrase",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,1);
        EditText alias=field("Shortcut or second spelling (optional)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,1);
        term.setImeOptions(EditorInfo.IME_ACTION_NEXT);alias.setImeOptions(EditorInfo.IME_ACTION_DONE);
        term.setFilters(new InputFilter[]{new InputFilter.LengthFilter(96)});
        alias.setFilters(new InputFilter[]{new InputFilter.LengthFilter(96)});
        space(12);add(term);space(9);add(alias);
        Runnable save=()->{
            String word=term.getText().toString().trim(),alt=alias.getText().toString().trim();
            if(word.isEmpty()){message("Enter a word or phrase first.");term.requestFocus();return;}
            if(!alt.isEmpty()&&!Writing.simpleWord(alt)){message("Use one word for the shortcut.");return;}
            personal.save(word,alt);personal.exceptions.edit().remove("hide/"+Writing.key(word)).apply();
            hideKeyboard();redraw();message("Saved to your dictionary.");
        };
        button("Save entry",true,save);
        alias.setOnEditorActionListener((v,id,e)->{if(id==EditorInfo.IME_ACTION_DONE){save.run();return true;}return false;});
        messageArea();
        ArrayList<String> list=new ArrayList<>(personal.dictionary.getAll().keySet());
        list.sort(String.CASE_INSENSITIVE_ORDER);
        section("Saved entries  ·  "+list.size());
        if(list.isEmpty())note("Hold your typed word in the suggestion strip to add it here.");
        for(String entry:list){
            String a=personal.dictionary.getString(entry,"");
            LinearLayout r=line();LinearLayout body=column();
            body.addView(type(entry,16,art.strong,INK));
            if(!a.isEmpty())body.addView(type(a,14,art.body,MUTED));
            pad(body,0,14,14);grow(r,body);
            bind(body,()->{
                term.setText(entry);alias.setText(a);term.requestFocus();term.setSelection(term.length());
                scroll.smoothScrollTo(0,0);
            });
            Studio.Icon remove=art.new Icon("delete",20,RUST);
            remove.setContentDescription("Remove "+entry);
            bind(remove,()->{personal.remove(entry);redraw();});
            r.addView(remove,u(45),u(50));add(r);lineRule();
        }
        if(!personal.exceptions.getAll().isEmpty()){
            section("Hidden suggestions");
            note("These words or corrections were dismissed. Tap one to allow it again.");
            for(String key:personal.exceptions.getAll().keySet()){
                String title=key.startsWith("hide/")?key.substring(5):key.replace(" • "," → ");
                item("undo",BLUSH,title,"Allow again",()->{personal.exceptions.edit().remove(key).apply();redraw();});
            }
        }
    }
    private void clearOption(String title,String key,Runnable clear){
        boolean armed=confirm.equals(key);
        TextView b=action(armed?"Tap again to confirm":title,false,()->{
            if(armed){clear.run();confirm="";redraw();message("Cleared.");}
            else{confirm=key;redraw();}
        });
        b.setTextColor(RUST);space(9);add(b);
    }
    private void discord(){
        DiscordLibrary library=DiscordLibrary.get(this);
        LinearLayout card=line();card.setBackground(art.paper(0xffe7e7ff,19,0));pad(card,15,17,17);
        Studio.Icon mark=art.new Icon("discord",27,0xfff8f8ff);
        mark.setBackground(art.paper(0xff535cd9,16,0));
        card.addView(mark,u(46),u(46));gap(card,13);
        LinearLayout detail=column();
        TextView title=type("",17,art.strong,INK),state=type("",13,art.body,0xff505178);
        pad(state,0,3,0);detail.addView(title);detail.addView(state);grow(card,detail);add(card);
        section("Discord account");
        EditText token=field("Discord account token",InputType.TYPE_CLASS_TEXT|
                InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,1);
        token.setImeOptions(EditorInfo.IME_ACTION_DONE|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        token.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
        if(Build.VERSION.SDK_INT>=29)token.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO);
        token.setTextDirection(View.TEXT_DIRECTION_LTR);token.setLongClickable(true);
        LinearLayout entry=line();pad(entry,0,10,0);grow(entry,token);gap(entry,8);
        Studio.Icon paste=art.new Icon("paste",22,INK);
        paste.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        paste.setContentDescription("Paste token");paste.setTooltipText("Paste token");
        paste.setBackground(art.tactile(0xffefece4,0xffe3dfd5,15,0));
        bind(paste,()->{
            Clips clips=new Clips(cfg,()->{});
            String text=clips.read(true);
            if(text.isEmpty()){message("No text on the clipboard.");return;}
            if(DiscordApi.authorization(text).isEmpty()){message("The clipboard doesn’t contain a valid token.");return;}
            clips.excludePaste();clips.excludePrivateValue(text);
            token.setText(text.trim());token.setSelection(token.length());notice.setVisibility(View.GONE);
        });
        entry.addView(paste,u(52),u(52));add(entry);
        Runnable connect=()->{
            String input=token.getText().toString();
            if(!library.connect(input)){
                message("Enter a valid Discord account token.");return;
            }
            new Clips(cfg,()->{}).excludePrivateValue(input);
            token.getText().clear();hideKeyboard();token.clearFocus();confirm="";
            notice.setVisibility(View.GONE);discordListener.run();
        };
        token.setOnEditorActionListener((v,id,key)->{
            if(id==EditorInfo.IME_ACTION_DONE){connect.run();return true;}return false;
        });
        TextView save=action("Connect & sync",true,connect);
        TextView sync=action("Refresh now",true,()->library.refresh(true));
        space(10);add(save);add(sync);
        TextView replace=action("Replace token",false,()->{
            if(confirm.equals("replace")){
                confirm="";token.getText().clear();hideKeyboard();
            }else confirm="replace";
            notice.setVisibility(View.GONE);discordListener.run();
            if(confirm.equals("replace"))token.requestFocus();
        });
        space(10);add(replace);
        messageArea();
        section("In the keyboard");space(9);
        intro("Open emoji in Discord and tap the Discord icon beside Stickers. Tap an emoji to insert its link into your draft.");
        intro("Browse by server or search by name. Search stays on this device. Jora checks for updates every 12 hours while you use Discord.");
        TextView storage=copy("The token is encrypted on this device using Android Keystore. Disconnect to remove it, the saved emoji and your recent picks.");
        add(storage);
        LinearLayout manage=column();add(manage);
        TextView clear=action("Clear recently used",false,()->{
            library.clearRecents();confirm="";message("Recent Discord emoji cleared.");
        });
        TextView disconnect=action("Disconnect",false,()->{
            if(confirm.equals("disconnect")){
                confirm="";library.disconnect();notice.setVisibility(View.GONE);
            }else confirm="disconnect";
            token.getText().clear();hideKeyboard();discordListener.run();
        });
        disconnect.setTextColor(RUST);
        for(View control:new View[]{clear,disconnect}){
            manage.addView(new Space(this),1,u(10));manage.addView(control,MATCH,WRAP);
        }
        discordListener=()->{
            DiscordLibrary.State s=library.state();
            boolean edit=confirm.equals("replace")||!s.connected()&&!s.busy;
            title.setText(s.connected()?s.catalogue.summary():s.busy?"Connecting…":"Server emoji");
            state.setText(s.status.isEmpty()?"Connect once to start browsing":s.status);
            state.setTextColor(s.problem?RUST:0xff505178);
            entry.setVisibility(edit?View.VISIBLE:View.GONE);save.setVisibility(edit?View.VISIBLE:View.GONE);
            save.setText(s.connected()?"Save & sync":"Connect & sync");
            if(edit)getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            sync.setVisibility(edit?View.GONE:View.VISIBLE);
            sync.setEnabled(!s.busy);sync.setAlpha(s.busy?.62f:1);
            sync.setText(s.busy?"Syncing…":"Refresh now");
            replace.setVisibility(s.connected()?View.VISIBLE:View.GONE);
            replace.setText(edit?"Cancel":"Replace token");
            manage.setVisibility(s.connected()&&!edit?View.VISIBLE:View.GONE);
            disconnect.setText(confirm.equals("disconnect")?"Tap again to disconnect":"Disconnect");
        };
        library.observe(discordListener);
        library.refresh(false);discordListener.run();
    }
    private void privacy(){
        intro("Typing models and dictionaries run on this device. The media pickers can connect to Tenor and Discord.");
        section("Where to personalise");
        toggle("incognito","Private typing","Turn off suggestions, learning, contacts, voice and clip history across apps.");
        toggle("learn","Learn from typing","Remember frequently accepted words and word pairs here on this device.");
        contacts();
        toggle("history","Clipboard history","Keep text copied while Jora is open. Unpinned clips expire after an hour.");
        item("prefs",BUTTER,"App preferences","Use different rules for individual apps",()->go("apps"));
        note("Password fields disable text suggestions. Private typing also ignores the saved dictionary. Device speech settings apply when using the microphone.");
        section("GIFs & stickers");
        toggle("tenor","Tenor","Load media when you open the picker. Tenor receives the searches you submit.");
        toggle("mediaHints","Suggest reactions","Use nearby words on device to suggest searches. Tap a suggestion to send it to Tenor.");
        note("Private typing and protected fields disable the picker. Favourites and recent items stay on this device.");
        clearOption("Clear Tenor history and favourites","tenorHistory",()->new TenorHistory(this).clear());
        clearOption("Clear cached media","tenorCache",()->{
            Context app=getApplicationContext();
            new Thread(()->{TenorClient.clear(app.getCacheDir());TenorProvider.clear(app);},"Jora-clear-media").start();
        });
        section("Discord");
        nav("discord","discord",0xffdedffe,"Manage your token and saved server emoji");
        section("Local data");
        clearOption("Clear learned words","learn",()->personal.learned.edit().clear().apply());
        clearOption("Clear clipboard and pins","clips",()->getSharedPreferences("clips",0).edit().clear().apply());
        clearOption("Clear recent emoji and emoticons","recent",()->{
            cfg.set("recent","");cfg.set("recentTextFaces","");
        });
        clearOption("Reset hidden suggestions","hide",()->personal.exceptions.edit().clear().apply());
        messageArea();button("Android app permissions",false,this::permissionScreen);
    }
    private void apps(){
        intro("Normal follows your keyboard settings. Suggest only keeps corrections manual. Private turns off suggestions and personal features in that app.");
        section("App rules");
        Map<String,String> labels=new HashMap<>();
        labels.put(getPackageName(),"Jora");
        PackageManager pm=getPackageManager();
        Intent intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for(ResolveInfo r:pm.queryIntentActivities(intent,0)){
            if(r.activityInfo!=null)labels.put(r.activityInfo.packageName,r.loadLabel(pm).toString());
        }
        for(String key:cfg.prefs.getAll().keySet()){
            if(key.startsWith("mode/")&&!labels.containsKey(key.substring(5)))labels.put(key.substring(5),key.substring(5));
        }
        ArrayList<String> ids=new ArrayList<>(labels.keySet());
        ids.sort(Comparator.comparing(labels::get,String.CASE_INSENSITIVE_ORDER));
        EditText filter=field("Find an app",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,1);
        space(12);add(filter);space(6);
        ArrayList<View> rows=new ArrayList<>();
        for(String id:ids){
            LinearLayout r=line();r.setMinimumHeight(u(61));pad(r,0,8,8);
            grow(r,type(labels.get(id),15,art.strong,INK));gap(r,10);
            String pref="mode/"+id;
            TextView mode=type("",13,art.strong,INK);mode.setGravity(Gravity.CENTER);pad(mode,13,10,10);r.addView(mode);
            Runnable update=()->{
                int v=cfg.number(pref,0);mode.setText(Config.MODE[v]);
                mode.setBackground(art.paper(v==0?0xffedeae3:v==1?BUTTER:MINT,15,0));
            };
            update.run();
            bind(r,()->{cfg.set(pref,(cfg.number(pref,0)+1)%3);update.run();});
            rows.add(r);add(r);
        }
        filter.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence t,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                String key=Writing.key(s.toString().trim());
                for(int i=0;i<rows.size();i++)
                    rows.get(i).setVisibility(Writing.key(labels.get(ids.get(i))).contains(key)?View.VISIBLE:View.GONE);
            }
            public void afterTextChanged(Editable e){}
        });
        note("Tap a row to cycle its mode. Changes take effect the next time the app opens a text field.");
    }
    private void hint(String title,String description){
        TextView name=type(title,17,art.strong,INK);pad(name,0,15,4);add(name);
        TextView body=copy(description);pad(body,0,0,15);add(body);lineRule();
    }
    private void help(){
        hint("Switch languages","Tap the globe. Hold the spacebar for English (UK), বাংলা (বাংলাদেশ) or the system keyboard picker.");
        hint("Type বাংলা","Tap ক then আ to get কা. Hold a vowel for its alternate form. Press ক, ্ and ষ for ক্ষ, or hold ক and slide to ক্ষ.");
        hint("Accept or keep","Tap a word in the strip. A blue candidate is the proposed correction. Backspace immediately after a change to reverse it.");
        hint("Teach or hide","Hold your original word to save it. Hold another suggestion to hide it. Manage the list in My dictionary.");
        hint("Review grammar","Finish a phrase and pause. Tap the ticked suggestion to apply it. Hold it for the reason.");
        hint("Select and move","Drag the spacebar to move the cursor. Swipe left from backspace to remove whole words. Tap Restore to bring them back.");
        hint("Type capitals","Double-tap or hold Shift for caps lock. Tap Shift again for lowercase.");
        hint("Glide","Slide through the letters of a word and lift. Pick another match from the strip, or press backspace to remove the word.");
        hint("Find a tool","Open the four squares above the keys for clipboard, edit controls, emoji, layout, private typing and more. Hold the comma for emoji, or slide to the gear for settings.");
        hint("Clipboard","Tap a clip to paste it. Hold for actions. Use the pencil to select several clips, or tap + in edit mode to save a new one.");
        hint("More suggestions","Swipe across the words above the keys to see the full list. Hold the word you typed to save it.");
        hint("Translate","Type into the translate bar and tap the translation key. If Android has no on-device translation for this pair, you can choose to open Google Translate.");
        hint("Emoji and emoticons","Scroll through all categories or tap a symbol to jump. Search emoji in English or বাংলা. Hold an emoji to choose a skin tone. Tap the smile made of punctuation for text faces.");
        hint("GIFs and stickers","Tap to insert or hold to preview, save a favourite or insert a link. Tap the clock for recent items. Hold the clock for favourites.");
        hint("Discord emoji","In Discord, the Discord icon replaces text faces. Tap an emoji to insert a link. Hold the refresh icon to open settings.");
        button("Open typing pad",true,()->go("practice"));
    }
    private void about(){
        sheet.addView(art.new PairPrint(),MATCH,u(148));space(19);
        String version="";
        try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        TextView name=type("Jora "+version,26,art.display,INK);add(name);
        note("A personal keyboard for English (UK) and বাংলা (বাংলাদেশ).");
        section("On this device");
        hint("English (UK)","UK word index and on-device next-word model. The optional English grammar model supplements review rules.");
        hint("বাংলা (বাংলাদেশ)","Bangla word index, contextual word sequences, inflection support and local agreement rules. The বাংলা layout uses contextual vowel forms.");
        hint("Local services","Android supplies speech recognition and autofill. Contact names require permission. Tenor supplies GIFs and stickers. Discord supplies custom emoji when connected.");
        hint("Type and symbols","DM Sans, Space Grotesk and Noto Sans Bengali. Emoji labels from Unicode CLDR. Device fonts display emoji.");
        button("Keyboard setup",false,()->go("setup"));
    }
}

