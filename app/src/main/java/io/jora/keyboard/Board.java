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
    }
    static final class Choice {
        final String label,code,value;
        Choice(String text,String action){this(text,action,text);}
        Choice(String text,String action,String data){label=text;code=action;value=data;}
    }
    private static final int LETTER=0,FUNC=1,ENTER=2,SPACE=3,TOOL=4,ROUND=5,CHIP=6,OPTION=7,
            TEXT=8,CARD=9,FACE=10,HEAD=11,ACTIVE=12,PLAIN=13,SMALL=14,SUB=15,DIGIT=16,HIGH=17;
    private static final int ABC=0,SYM=1,EXTRA=2;
    static final int TEXT_INPUT=0,NUMBER=1,PHONE=2,DATETIME=3;
    private static final String[] ALTS={"@","#","£","_","&","-","+","(",")","/","*","\"","'",":",";","!","?"};
    private static final int[][] COLOURS={
        // backdrop, keys, modifier, action, ink, secondary, active ink, accent, pressed
        {0xffe7ecf4,0xfffcfdff,0xffd2dceb,0xffacc7f7,0xff1e2126,0xff464b55,0xff102f5b,0xff255da2,0xffbbccec},
        {0xff191c20,0xff35393e,0xff404754,0xff304d75,0xfff1f2f6,0xffc8cfda,0xffd6e5ff,0xffaac7ff,0xff535f75},
        {0xfff0e9da,0xfffffcf4,0xffe4d8bf,0xfff5b967,0xff312d26,0xff60554a,0xff412300,0xff895300,0xffdcc6a3},
        {0xffd6ede9,0xfff8fffc,0xffbcdcd6,0xff8ad2c6,0xff122321,0xff385350,0xff003b35,0xff00665c,0xff9dccbe},
        {0xff000000,0xff1d1e23,0xff282c34,0xff274777,0xffeeeeef,0xffc6ccd6,0xffddeaff,0xffa5c9ff,0xff384660}
    };
    static int[] palette(Config cfg){
        return paletteAt(cfg,cfg.number("theme",0));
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
        boolean glide,selected;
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
    private String search="",message="",voiceState="",activeClip="";
    private int page,group,swipeWords;
    private List<Choice> choices=Collections.emptyList();
    private List<String> replies=Collections.emptyList();
    private List<Clips.Entry> clipList=Collections.emptyList();
    private List<Emoji.Entry> faces=Collections.emptyList();
    private Emoji emoji;
    private float left,width,row,top,alphabet,usable,inset,numHeight,kw,gap;
    private boolean showDigits,strip,hasMore,showTools,searchShift;
    private int nrows;
    private int keyboardHeight;
    int input;
    boolean decimal,signed,forcedAscii,email,url,privateMode,secret,noData,glideable=true,selection;
    boolean bn,upper,locked,misspelled;
    String prefix="",action="enter",actionLabel="";
    boolean previewOnly;
    private static final String[] CARDS={"emoji","clip","edit","theme","gif","stickers","number","height","hand","private","reply","settings"};
    private static final String[] NAMES={"Emoji","Clipboard","Text editing","Theme","GIFs","Stickers","Number row","Resize","One-handed","Private","Replies","Settings"};

    Board(Context c,Config options,Clips clips,Host listener){
        super(c);cfg=options;this.clips=clips;host=listener;previewOnly=listener==null;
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
    void setEmoji(Emoji data){emoji=data;getFaces();refresh();}
    private void getFaces(){
        if(emoji!=null&&("emoji".equals(panel)||"find".equals(panel)))
            faces=emoji.list(group,search,noData);
    }
    void clipsChanged(){
        if("clip".equals(panel)){clipList=clips.recent();page=0;refresh();}
    }
    void setChoices(List<Choice> list,boolean typo){
        choices=list;misspelled=typo;
        if(("candidates".equals(panel)&&list.isEmpty()))panel="";
        refresh();
    }
    void clearSession(){
        stopTouch();
        choices=Collections.emptyList();replies=Collections.emptyList();clipList=Collections.emptyList();
        faces=Collections.emptyList();inlineRow.removeAllViews();
        panel=search=message=voiceState=activeClip=prefix="";group=page=layer=0;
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
        if(panel.equals("voice"))send("stopVoice","");
        else if(!panel.isEmpty())open(panel.equals("find")?"emoji":"");
        else if(layer!=ABC){layer=ABC;refresh();}
        else return false;
        return true;
    }
    String panel(){return panel;}
    void open(String mode){
        if(!mode.equals("emoji")&&!mode.equals("find"))search="";
        panel=mode;page=0;activeClip="";showTools=false;message="";
        if(!mode.equals("reply"))replies=Collections.emptyList();
        if(!mode.equals("clip"))clipList=Collections.emptyList();
        if(mode.equals("clip")&&!noData)clipList=clips.recent();
        if(mode.equals("reply")&&!noData)replies=Replies.forText(clips.read(false),bn);
        if(mode.equals("find")){searchShift=false;layer=ABC;}
        getFaces();refresh();resize();
        if(a11y!=null&&a11y.isEnabled())sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
    }
    void backToLetters(){layer=ABC;resize();}
    void afterSeparator(){if(layer!=ABC&&cfg.yes("autoSymbols"))backToLetters();}
    private boolean editing(){return panel.isEmpty()||panel.equals("find");}
    private boolean digits(){return input!=TEXT_INPUT&&!panel.equals("find");}
    private boolean capitals(){return panel.equals("find")?searchShift:upper;}
    private boolean bengali(){return bn&&!forcedAscii;}
    private int px(float v){return Math.round(v*dp);}
    @Override protected void onMeasure(int wSpec,int hSpec){
        int w=MeasureSpec.getSize(wSpec);
        if(w<=0)w=getResources().getDisplayMetrics().widthPixels;
        int screen=getResources().getDisplayMetrics().heightPixels;
        boolean landscape=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        float scale=Math.max(.72f,Math.min(1.35f,cfg.number("height",100)*.01f));
        boolean bd=bengali()&&!digits();
        strip=(cfg.yes("strip")&&!secret&&!digits()||!panel.isEmpty())&&!previewOnly;
        if(previewOnly)strip=true;
        showDigits=(cfg.yes("number")||secret)&&!digits();
        top=strip?px(landscape?38:46):px(3);
        nrows=bd?6:4;
        row=px(landscape?(bd?33:39):(bd?44:54))*scale;
        inset=px(landscape?3:6);
        numHeight=showDigits?row*.78f:0;
        float desired=top+row*nrows+inset+numHeight;
        float cap=screen*(landscape?.67f:.54f);
        if(previewOnly)cap=desired;
        int h=resolveSize(Math.round(Math.min(desired,cap)),hSpec);
        h=Math.max(h,1);keyboardHeight=h;
        row=(h-top-inset)/(nrows+(showDigits?.78f:0));numHeight=showDigits?.78f*row:0;
        build(w,h);
        LayoutParams lp=(LayoutParams)inline.getLayoutParams();
        lp.leftMargin=(int)left+px(48);lp.topMargin=0;lp.width=(int)Math.max(1,width-px(52));lp.height=(int)top;
        inline.measure(MeasureSpec.makeMeasureSpec(lp.width,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(lp.height,MeasureSpec.EXACTLY));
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
        keys.clear();
        if(row<=0)return;
        hand=previewOnly?0:cfg.number("hand",0);
        float side=(hand==1||hand==2)?Math.min(w*.22f,dp*112):0;
        left=dp*2+(hand==2?side:0);width=w-side-dp*4;
        gap=hand==3&&editing()&&!digits()?Math.min(width*.16f,dp*110):0;
        kw=(width-gap)/10;
        usable=h-inset-top;
        alphabet=top+numHeight;
        hasMore=false;
        if(side>0){
            float sideX=hand==1?w-side:0;
            icon("wide","keyboard","Full width",TOOL,sideX,h*.25f,side,h*.16f);
            icon("flip",hand==1?"right":"left","Move keyboard",TOOL,sideX,h*.42f,side,h*.16f);
            icon("height","height","Resize",TOOL,sideX,h*.59f,side,h*.16f);
        }
        boolean withInline=inlineRow.getChildCount()>0&&panel.isEmpty()&&!showTools&&strip&&message.isEmpty();
        int visibility=withInline?VISIBLE:GONE;
        if(inline.getVisibility()!=visibility)inline.setVisibility(visibility);
        if(editing()){
            if(strip){
                if(panel.equals("find"))findBar();
                else toolbar(withInline);
            }
            if(digits())numberKeys();
            else letters();
        }else panels();
    }
    private void toolbar(boolean withInline){
        float unit=Math.min(dp*47,width/6.8f);
        icon("tools",privateMode?"private":"tools",privateMode?"Private keyboard tools":"Tools",ROUND,left,0,unit,top);
        if(withInline)return;
        float x=left+unit,w=width-unit;
        if(!message.isEmpty()){text(message,HEAD,x,0,w,top).size(14);return;}
        if(!choices.isEmpty()&&!showTools){
            int n=Math.min(3,choices.size());
            float end=Math.min(dp*34,width*.097f),space=(w-end)/n;
            for(int i=0;i<n;i++){
                Choice item=choices.get(i);
                add(item.code,item.value,item.label,CHIP,x+i*space,0,space,top)
                        .selected(item.code.equals("correct")||item.code.equals("proof")||item.code.equals("restore"));
            }
            if(choices.size()>3)icon("candidates","expand","All suggestions",TOOL,left+width-end,0,end,top);
            else if(!noData)icon("mic","mic","Voice typing",TOOL,left+width-end,0,end,top);
            else icon("bar","more","Toolbar",TOOL,left+width-end,0,end,top);
            return;
        }
        String[] ids=noData?new String[]{"emoji","edit","theme","settings","undo","bar"}:
                new String[]{"emoji","clip","settings","theme","undo","mic"};
        for(int i=0;i<ids.length;i++){
            String id=ids[i];
            if(showTools&&i==ids.length-1)id="bar";
            icon(id,id.equals("bar")?"keyboard":id,describe(id),id.equals("mic")?ROUND:TOOL,x+i*w/ids.length,0,w/ids.length,top);
        }
    }
    private static String describe(String id){
        for(int i=0;i<CARDS.length;i++)if(id.equals(CARDS[i]))return NAMES[i];
        switch(id){
            case "mic":return "Voice typing";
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
        String tail=panel.equals("find")?search:prefix;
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
                    if(r==0&&!showDigits)symbol=Keys.digit(j+1,bd);
                    else if(!bd&&r>0&&cfg.yes("longSymbols"))symbol=ALTS[(r==1?0:9)+j];
                    if(bd&&"্".equals(base))symbol="ং";
                    if(bd&&"র".equals(base))symbol="র্";
                    if(bd&&"য".equals(base))symbol="্য";
                    if(!symbol.isEmpty())k.hint(Keys.visual(symbol));
                    LinkedHashSet<String> alternatives=new LinkedHashSet<>();
                    if(!base.equals(v)&&bd)alternatives.add(base);
                    if(!symbol.isEmpty())alternatives.add(symbol);
                    if(bd&&base.equals("অ"))alternatives.add("অ্যা");
                    if(bd&&base.equals("র"))alternatives.add("্র");
                    String[] items=holds.get(base);
                    if(items!=null)for(String s:items)alternatives.add(capitals()&&!bd?s.toUpperCase(Writing.UK):s);
                    alternatives.remove(v);alternatives.remove("");
                    if(!alternatives.isEmpty())k.alts(alternatives.toArray(new String[0]));
                }
            }
            float base=alphabet+row*(rows.length-1);
            if(!bd)special("shift",locked?"lock":capitals()?"upper":"shift",locked?"Caps lock":"Shift",0,base,1.5f)
                    .selected(capitals());
            special("del","del","Backspace",bd?9:8.5f,base,bd?1:1.5f);
        }else{
            String[] lines=bd?(layer==SYM?Keys.BD_SYMBOL:Keys.BD_MORE):(layer==SYM?Keys.SYMBOL:Keys.MORE);
            float height=(usable-row)/3;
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
        float y=top+usable-row;
        String sym=layer==ABC?(bd?"?১২৩":"?123"):(bd?"কখগ":"ABC");
        key("symbols","",sym,FUNC,0,y,1.46f,row).size(15).say(layer==ABC?"Symbols":"Letters");
        String comma=layer==ABC?(email?"@":url?"/":","):",";
        key("type",comma,comma,LETTER,1.46f,y,.96f,row).alts("⋮",",","@","/",";",":","!","?").hint("⚙");
        float next=2.42f;
        if(cfg.yes("languageKey")&&!forcedAscii){
            special("lang","globe","Switch language",next,y,.96f);next+=.96f;
        }
        if(layer!=ABC){
            key("type","/","/",LETTER,next,y,.94f,row).alts("\\","|","@");next+=.94f;
        }else if(cfg.yes("emojiKey")&&!secret&&!panel.equals("find")){
            special("emoji","smile","Emoji",next,y,.96f);next+=.96f;
        }
        float end=7.54f;
        if(layer!=ABC){end-=.9f;key("type","_","_",LETTER,end,y,.9f,row).alts("-","+","=");}
        String spaceLabel=bd?"বাংলা":(end-next<3.2f?"English":"English (UK)");
        if(gap>dp*30){
            float half=(end-next)*kw/2;
            add("space","","",SPACE,keyX(next),y,half,row).icon("space").say("Space");
            add("space","",bd?"বাংলা":"EN",SPACE,keyX(next)+half+gap,y,half,row).say("Space");
        }else key("space","",spaceLabel,SPACE,next,y,end-next,row).say("Space");
        String dot=bd&&!email&&!url&&layer==ABC?"।":".";
        Key punct=key("type",dot,dot,LETTER,7.54f,y,1,row);
        if(email||url)punct.alts(".com",".co.uk",".bd",".net",".org",".com.bd");
        else punct.alts("?", "!",",","।",".",":",";","…","@","'","\"","(",")","-","/","&");
        Key ret=key("enter","","",ENTER,8.54f,y,1.46f,row).say("Enter");
        if(panel.equals("find"))ret.icon("search").say("Show results");
        else if(!actionLabel.isEmpty()) {
            keys.remove(ret);key("enter","",actionLabel,ENTER,8.54f,y,1.46f,row).size(14);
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
        if(panel.equals("clip"))icon("history",cfg.yes("history")?"check":"plus","Toggle history",ROUND,left+width-side,0,side,top).selected(cfg.yes("history"));
        else if(panel.equals("voice"))icon("stopVoice","close","Stop listening",TOOL,left+width-side,0,side,top);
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
                        .selected(cfg.number("theme",0)==i);
                break;
            case "clip":clipboardPanel();break;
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
            case "emoji":emojiPanel();break;
            case "gif":case "stickers":
                String title=panel.equals("gif")?"GIFs":"Stickers";
                head(title);
                icon("",panel,title,TOOL,left,top+usable*.09f,width,usable*.27f).size(40);
                text(title+" are on hold",HEAD,left,top+usable*.35f,width,usable*.19f).size(18);
                text("Reserved for Tenor",SUB,left,top+usable*.54f,width,usable*.16f);
                mediaTabs();break;
        }
    }
    private void button(String code,String data,String title,int i,int count,boolean selected){
        float h=usable/count;
        add(code,data,title,selected?ACTIVE:OPTION,left+dp*6,top+i*h,width-12*dp,h);
    }
    private void clipboardPanel(){
        head("Clipboard");
        float cell=width/6,h=usable/4;
        add("paste","","Paste current clip",ACTIVE,left,top,width*.66f,h);
        add("history","",cfg.yes("history")?"History on":"History off",OPTION,left+width*.66f,top,width*.34f,h);
        if(!cfg.yes("history")){
            text("Save recent clips on this device?",HEAD,left,top+h*1.25f,width,h*.8f).size(16);
            text("Unpinned text expires after an hour.",SUB,left,top+h*1.91f,width,h*.7f);
            add("history","","Turn on history",OPTION,left+width*.17f,top+h*2.9f,width*.66f,h);
        }else if(clipList.isEmpty()){
            text("Your copied text will appear here",HEAD,left,top+h*1.8f,width,h).size(15);
        }else{
            float slot=Math.min(38*dp,cell*.8f);
            int start=page*3,end=Math.min(start+3,clipList.size());
            hasMore=end<clipList.size();
            for(int i=start;i<end;i++){
                Clips.Entry e=clipList.get(i);
                float y=top+(i-start+1)*h;
                add("useClip",e.key,e.text.replaceAll("\\s+"," "),OPTION,left,y,width-3*slot,h);
                add("pin",e.key,"",TOOL,left+width-3*slot,y,slot,h).icon("pin").selected(e.pinned).say(e.pinned?"Unpin":"Pin");
                add("deleteClip",e.key,"",TOOL,left+width-2*slot,y,slot,h).icon("delete").say("Delete clip");
            }
            if(page>0)icon("prev","collapse","Newer clips",TOOL,left+width-slot,top+h,slot,h);
            if(hasMore)icon("more","expand","Older clips",TOOL,left+width-slot,top+3*h,slot,h);
        }
    }
    private void mediaTabs(){
        float h=Math.min(dp*44,usable*.21f);
        float y=top+usable-h;
        String[] actions={"abc","emoji","gif","stickers","del"};
        String[] images={"keyboard","smile","gif","stickers","del"};
        for(int i=0;i<5;i++)
            icon(actions[i],images[i],describe(actions[i]),panel.equals(actions[i])?ROUND:TOOL,left+i*width/5,y,width/5,h)
                    .selected(panel.equals(actions[i]));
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
    private void emojiPanel(){
        float q=Math.min(dp*44,top),bar=Math.min(dp*44,usable*.21f),tabs=Math.min(dp*36,usable*.17f);
        icon("abc","back","Back to keyboard",TOOL,left,0,q,top);
        add("find","",search.isEmpty()?(bengali()?"ইমোজি খুঁজুন":"Search emoji"):search,FUNC,left+q,0,width-2*q,top).size(15);
        if(!search.isEmpty())icon("clearSearch","close","Clear",TOOL,left+width-q,0,q,top);
        else icon("find","search","Search emoji",TOOL,left+width-q,0,q,top);
        float tag=width/10;
        for(int i=0;i<10;i++){
            Key k=add("tab",""+i,Emoji.TABS[i],SMALL,left+i*tag,top,tag,tabs).say(Emoji.LABEL[i]).selected(search.isEmpty()&&group==i);
            if(i==0)k.icon("clock");
        }
        float area=usable-bar-tabs;
        int cols=Math.max(5,(int)(width/(dp*40))),rows=Math.max(2,Math.round(area/(dp*43)));
        int count=cols*rows,start=page*count;
        if(start>=faces.size())start=page=0;
        hasMore=faces.size()>start+count;
        if(faces.isEmpty())text(emoji==null?"Loading emoji…":"No matches",SUB,left,top+tabs,width,area);
        for(int i=0;i<count&&i+start<faces.size();i++)
            face(faces.get(start+i),left+(i%cols)*width/cols,top+tabs+(i/cols)*area/rows,width/cols,area/rows);
        mediaTabs();
        if(page>0)icon("prev","reverse","Previous page",TOOL,left+width*.135f,top+usable-bar,width*.125f,bar);
        if(hasMore)icon("more","chev","Next page",TOOL,left+width*.74f,top+usable-bar,width*.125f,bar);
    }


    private final RectF shape=new RectF();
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
    private void keyFace(Canvas c,Key k,boolean pressed,boolean borders){
        RectF r=k.bounds;float cx=r.centerX(),cy=r.centerY(),w=r.width(),h=r.height();
        float hMargin=Math.min(dp*2.2f,w*.075f),v=Math.min(dp*3.1f,h*.065f);
        int tint=colour[4],bg=0,kind=k.kind;
        float radius=Math.min(5.5f*dp,h*.18f);
        float size=dp*22,ico=dp*23;
        boolean bold=false;
        shape.set(r);shape.inset(hMargin,v);
        switch(kind){
            case LETTER:
                bg=borders?colour[1]:0;
                size=Math.min(h*.55f,dp*(bengali()?20f:22.5f));
                if(k.value.equals(",")||k.value.equals(".")||k.value.equals("।"))size=dp*23;
                break;
            case FUNC:
                bg=colour[2];tint=colour[4];radius=h/2;
                if(k.selected){bg=colour[3];tint=colour[6];}break;
            case ENTER:
                bg=colour[3];tint=colour[6];radius=h/2;ico=dp*24;break;
            case SPACE:case DIGIT:
                bg=(borders||kind==SPACE)?colour[1]:0;tint=colour[kind==SPACE?5:4];
                size=dp*(kind==SPACE?14:18);break;
            case TOOL:case SMALL:case ROUND:{
                tint=k.selected?colour[7]:colour[5];ico=dp*(kind==SMALL?18:21);
                float half=Math.min(dp*(kind==SMALL?15:17),Math.min(w,h)*.43f);
                if(k.size>0)ico=k.size*dp;
                shape.set(cx-half,cy-half,cx+half,cy+half);
                if(kind==ROUND||k.selected)bg=k.selected?colour[3]:colour[2];
                if(k.icon.equals("tools")){bg=colour[5];tint=colour[0];ico=dp*18;}
                if(k.icon.equals("private")){bg=colour[7];tint=colour[0];ico=dp*20;}
                radius=half;
                if(kind==SMALL)size=dp*17;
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
            if((kind==LETTER||kind==SPACE||kind==DIGIT)&&!pressed){
                temp.set(shape);temp.offset(0,dp*.85f);
                round(c,temp,radius,0x25000000);
            }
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
            }else ink.draw(c,k.icon,cx,iy,Math.min(ico,Math.min(w,h)*.74f),tint);
        }
        if(!k.hint.isEmpty()){
            float hintSize=Math.min(dp*10.4f,h*.235f);
            float hx=shape.right-Math.max(dp*7,hintSize*.53f*k.hint.length()+dp*2);
            label(c,k.hint,hx,shape.top+hintSize*.75f,w*.72f,hintSize,colour[5],false);
        }
        if(k.size>0)size=dp*k.size;
        if(!k.label.isEmpty()){
            float y=kind==CARD?cy+h*.195f:cy;
            if(kind==LETTER&&!k.hint.isEmpty())y+=dp*1.6f;
            float margin=(kind==CHIP||kind==OPTION||kind==HEAD||kind==SUB||kind==CARD)?10*dp:4*dp;
            size=Math.min(size,Math.max(8*dp,h*.72f));
            label(c,k.label,cx,y,w-margin,size,tint,bold);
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
            int effect=k.action.equals("del")?AudioManager.FX_KEYPRESS_DELETE:k.action.equals("enter")?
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
            Key k=keys.get(i);if(k.bounds.contains(x,y)&&!k.action.isEmpty())return k;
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
        if(code.equals("del")&&cfg.yes("scrub")&&!secret&&editing()&&!panel.equals("find")){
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
        if((panel.equals("emoji")||panel.equals("clip")||downKey.kind==CHIP)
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
                else if(k.action.equals("glyph"))commitFace(value);
                else if(k.action.equals("enter"))send("line","");
                else type(value);
            }
        }else if(gliding&&trace!=null){
            point(x,y);
            if(host!=null)host.glide(trace);
        }else if(sliding){
            if(k.action.equals("del")&&swipeWords>0)send("scrub",""+swipeWords);
            else if(k.kind==CHIP)open("candidates");
            else if(panel.equals("emoji")||panel.equals("clip")){
                float delta=Math.abs(dx)>Math.abs(dy)?dx:dy;
                if(delta<0&&hasMore)page++;else if(delta>0&&page>0)page--;
                refresh();
            }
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
        stopTouch();handler.removeCallbacksAndMessages(null);super.onDetachedFromWindow();
    }
    private void longPress(){
        Key k=downKey;
        if(k==null||sliding||gliding)return;
        String command=k.action;
        held=true;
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
            case "symbols":open("edit");break;
            default:
                if(k.alts!=null&&k.alts.length>0)popup(k.alts);
                else {held=false;return;}
        }
        feedback(k,true);invalidate();
    }
    private void type(String text){
        if(panel.equals("find")){
            if(search.length()<40)search+=text;
            page=0;searchShift=false;getFaces();refresh();
        }else send("type",text);
    }
    private void commitFace(String glyph){
        if(emoji!=null&&!noData)emoji.remember(glyph);
        if(panel.equals("find"))open("emoji");
        send("glyph",glyph);
    }
    private void send(String cmd,String value){if(host!=null)host.press(cmd,value);}
    private void activate(Key k){
        String cmd=k.action,v=k.value;
        if(panel.equals("find")){
            if(cmd.equals("del")){
                if(!search.isEmpty())search=search.substring(0,search.length()-Writing.deleteUnits(search));
                getFaces();refresh();return;
            }else if(cmd.equals("enter")){open("emoji");return;}
            else if(cmd.equals("space")){type(" ");return;}
            else if(cmd.equals("shift")){searchShift=!searchShift;refresh();return;}
        }
        switch(cmd){
            case "type":type(v);return;
            case "abc":
                if(panel.equals("voice"))send("stopVoice","");
                open("");return;
            case "bar":showTools=!showTools;refresh();return;
            case "tools":case "switch":case "emoji":case "gif":case "stickers":case "edit":case "clip":
            case "hand":case "height":case "theme":case "find":case "candidates":case "reply":
                if((cmd.equals("clip")||cmd.equals("reply"))&&noData)return;
                open(cmd);return;
            case "globe":open("switch");return;
            case "clearSearch":search="";getFaces();page=0;refresh();return;
            case "tab":search="";group=Integer.parseInt(v);page=0;getFaces();refresh();return;
            case "glyph":commitFace(v);return;
            case "prev":if(page>0)page--;refresh();return;
            case "more":if(hasMore)page++;refresh();return;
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
            case "history":
                cfg.set("history",!cfg.yes("history"));clips.start(!noData);clipsChanged();return;
            case "pin":clips.pin(v);clipsChanged();return;
            case "deleteClip":clips.remove(v);clipsChanged();return;
            case "useClip":send("pasteText",clips.value(v));return;
            case "chooseLang":open("");send(cmd,v);return;
            case "pasteText":if(panel.equals("reply"))open("");break;
            case "mic":if(noData)return;break;
        }
        if(panel.equals("candidates"))open("");
        showTools=false;send(cmd,v);
    }


    /** Virtual button tree keeps this custom canvas navigable via touch exploration. */
    private int focused=-1,hovered=-1;
    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider(){return previewOnly?null:nodes;}
    private void virtualEvent(int id,int what){
        if(a11y==null||!a11y.isEnabled()||getParent()==null||id<0||id>=keys.size())return;
        AccessibilityEvent e=AccessibilityEvent.obtain(what);
        e.setPackageName(getContext().getPackageName());e.setSource(this,id);
        e.setClassName("android.widget.Button");e.setContentDescription(keys.get(id).description());
        getParent().requestSendAccessibilityEvent(this,e);
    }
    @Override public boolean dispatchHoverEvent(MotionEvent e){
        if(a11y==null||!a11y.isTouchExplorationEnabled())return super.dispatchHoverEvent(e);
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
            node.setEnabled(true);node.setVisibleToUser(isShown());node.setFocusable(true);node.setClickable(true);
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

