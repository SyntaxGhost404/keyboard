package io.jora.keyboard;

import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;

/** Full-width picker surface inside ImeFrame's safe rectangle. No typing-key metrics here. */
abstract class ExpressionPanel extends FrameLayout {
    static final int FILL=-1,WRAP=-2;
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private static final String[] ACTIONS={"abc","emoji","gif","stickers","emoticons","del"};
    private static final String[] TITLES={"Back to keyboard","Emoji","GIFs","Stickers","Emoticons","Backspace"};
    private static final String[] ICONS={"","smile","gif","stickers","emoticons","del"};

    final Board owner;
    final Config cfg;
    final KeyArt art;
    final int[] c;
    final boolean bn;
    final float density;
    final LinearLayout header,stack;
    final FrameLayout body;
    private final LinearLayout footer;
    private View repeating;
    private int repeats;

    // Portrait reference: 360dp wide, ~388dp above the navigation inset. Give tablets a
    // ceiling and keep an editor visible in short, split-screen and landscape windows.
    static int preferredHeight(int width,int screen,float density,boolean landscape){
        int wanted=Math.round(Math.max(360*density,Math.min(508*density,width+28*density)));
        return Math.min(wanted,Math.round(screen*(landscape?.68f:.55f)));
    }

    ExpressionPanel(Board owner,Config cfg,KeyArt art,String mode){
        super(owner.getContext());this.owner=owner;this.cfg=cfg;this.art=art;bn=owner.bn;
        density=getResources().getDisplayMetrics().density;
        c=Board.palette(cfg).clone();
        if(cfg.dark()){
            if(cfg.number("theme",2)!=5)c[0]=0xff1c1c1c;
            c[1]=0xff292a2c;c[4]=0xffcbccce;c[5]=0xffa2a2a2;
        }
        setClickable(true);setLayoutDirection(LAYOUT_DIRECTION_LTR);setBackgroundColor(c[0]);
        stack=group(false);addView(stack,new LayoutParams(FILL,FILL));
        header=group(true);header.setGravity(Gravity.CENTER_VERTICAL);
        stack.addView(header,new LinearLayout.LayoutParams(FILL,dp(52)));
        body=new FrameLayout(getContext());
        stack.addView(body,new LinearLayout.LayoutParams(FILL,0,1));
        footer=group(true);footer.setGravity(Gravity.CENTER_VERTICAL);
        stack.addView(footer,new LinearLayout.LayoutParams(FILL,dp(48)));
        for(int i=0;i<ACTIONS.length;i++){
            if((i==2||i==3)&&!owner.mediaEnabled())continue;
            boolean discord=i==4&&owner.discordTab();
            String action=discord?"discord":ACTIONS[i];
            boolean selected=mode.equals(action),end=i==0||i==5;
            FrameLayout slot=new FrameLayout(getContext());
            View cap=i==0?text(bn?"কখগ":"ABC",16,c[4],false)
                    :new Icon(discord?"discord":ICONS[i],c[selected?6:4],i==5?29:i==2?27:discord?23:25);
            cap.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            slot.addView(cap,new LayoutParams(FILL,FILL,Gravity.CENTER));
            button(slot,discord?"Discord emoji":TITLES[i],Color.TRANSPARENT,16,()->{
                if(selected)toTop();
                else if(action.equals("abc")){owner.backToLetters();owner.closePanel();}
                else if(action.equals("del"))owner.mediaDelete();
                else if(action.equals("gif")||action.equals("stickers"))
                    owner.mediaBrowse(action.equals("stickers"),currentQuery());
                else owner.open(action);
            });
            if(!end)cap.setBackground(shape(selected?c[3]:c[1],selected?19:12));
            if(i==5)slot.setOnLongClickListener(v->{
                if(!active())return false;
                repeating=v;repeats=0;owner.clipFeedback(true);repeat.run();return true;
            });
            slot.setSelected(selected);
            footer.addView(slot,new LinearLayout.LayoutParams(0,FILL,i==0?63:i==5?67:57.5f));
        }
    }
    private final Runnable repeat=new Runnable(){
        @Override public void run(){
            if(repeating==null||!repeating.isPressed()||!isAttachedToWindow()||!active()){
                repeating=null;return;
            }
            owner.mediaDelete();repeats++;
            postDelayed(this,repeats<6?74:repeats<22?50:34);
        }
    };
    @Override protected void onDetachedFromWindow(){
        repeating=null;removeCallbacks(repeat);super.onDetachedFromWindow();
    }
    abstract boolean active();
    abstract void toTop();
    String currentQuery(){return "";}
    @Override protected void onMeasure(int wSpec,int hSpec){
        int h=MeasureSpec.getSize(hSpec);
        header.getLayoutParams().height=Math.min(h/4,dp(52));
        footer.getLayoutParams().height=Math.min(h/4,dp(48));
        int width=MeasureSpec.getSize(wSpec);
        int capWidth=Math.min(dp(52),Math.round(width*0.145f));
        for(int i=1;i<footer.getChildCount()-1;i++){
            View cap=((ViewGroup)footer.getChildAt(i)).getChildAt(0);
            cap.getLayoutParams().width=capWidth;
            cap.getLayoutParams().height=Math.min(dp(38),Math.max(1,footer.getLayoutParams().height-dp(6)));
        }
        super.onMeasure(wSpec,hSpec);
    }
    int dp(float value){return Math.round(value*density);}
    LinearLayout group(boolean horizontal){
        LinearLayout v=new LinearLayout(getContext());
        v.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);return v;
    }
    GradientDrawable shape(int color,float radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    TextView text(String value,float size,int color,boolean bold){
        TextView v=new TextView(getContext());v.setText(value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_DIP,size);v.setTypeface(bold?MEDIUM:Typeface.DEFAULT);
        v.setIncludeFontPadding(false);v.setTextColor(color);v.setGravity(Gravity.CENTER);
        v.setMaxLines(1);v.setHorizontallyScrolling(false);v.setEllipsize(TextUtils.TruncateAt.END);
        v.setTextDirection(TEXT_DIRECTION_FIRST_STRONG_LTR);return v;
    }
    void button(View v,String label,int background,int radius,Runnable onClick){
        v.setFocusable(true);v.setContentDescription(label);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf((c[4]&0xffffff)|0x26000000),
                shape(background,radius),shape(Color.WHITE,radius)));
        v.setOnClickListener(a->{if(active()){owner.clipFeedback(false);onClick.run();}});
    }
    final class Icon extends View {
        final String symbol;
        final int tint,size;
        Icon(String key,int color,int unit){
            super(ExpressionPanel.this.getContext());symbol=key;tint=color;size=unit;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas canvas){
            art.draw(canvas,symbol,getWidth()/2f,getHeight()/2f,dp(size),tint);
        }
    }
    View icon(String key,String title,boolean selected,Runnable action){
        Icon view=new Icon(key,c[selected?6:4],key.equals("gif")?25:21);
        button(view,title,selected?c[3]:0,20,action);
        view.setSelected(selected);view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);return view;
    }
    void searchBar(String title,String hint,String query,Runnable edit,Runnable clear,View trailing){
        header.removeAllViews();
        header.setPadding(dp(8),0,dp(8),0);
        LinearLayout search=group(true);search.setGravity(Gravity.CENTER_VERTICAL);
        button(search,title,c[1],19,edit);
        if(!query.isEmpty()&&android.os.Build.VERSION.SDK_INT>=30)search.setStateDescription(query);
        search.addView(new Icon("search",c[4],20),dp(36),FILL);
        TextView prompt=text(query.isEmpty()?hint:query,14,c[4],false);
        prompt.setPadding(dp(6),0,dp(5),0);prompt.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        prompt.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        search.addView(prompt,new LinearLayout.LayoutParams(0,FILL,1));
        if(!query.isEmpty())search.addView(icon("close","Clear search",false,clear),dp(36),FILL);
        header.addView(search,new LinearLayout.LayoutParams(0,dp(36),1));
        if(trailing!=null){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(36),dp(36));
            lp.leftMargin=dp(4);header.addView(trailing,lp);
        }
    }
    TextView heading(String label){
        TextView v=text(label,12.5f,c[5],false);
        v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);v.setPadding(dp(12),0,dp(12),0);
        if(android.os.Build.VERSION.SDK_INT>=28)v.setAccessibilityHeading(true);
        return v;
    }
}
