package io.jora.keyboard;

import android.content.Context;
import android.graphics.Insets;
import android.graphics.Rect;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.accessibility.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

/** Exercise the actual input view hierarchy and its touch coordinates under changing system bars. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk={29,30,35},qualifiers="w360dp-h800dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class InsetTest implements InputType {
    private Board board;
    private Config cfg;
    private ImeFrame frame;
    private final ArrayList<String> presses=new ArrayList<>();
    private int cases;

    @Before public void start(){
        Context ctx=RuntimeEnvironment.getApplication();
        cfg=new Config(ctx);cfg.prefs.edit().clear().putBoolean("vibrate",false).apply();
        board=new Board(ctx,cfg,new Clips(cfg,()->{}),new Board.Host(){
            @Override public void press(String k,String v){presses.add(k);}
            @Override public void glide(Glide.Trace t){}
        });
        frame=new ImeFrame(ctx,board,Board.palette(cfg)[0]);
    }
    private void field(int type,boolean bn){
        board.clearSession();cfg.set("bn",bn);
        EditorInfo e=new EditorInfo();e.inputType=type;e.imeOptions=EditorInfo.IME_ACTION_NEXT;
        new Field(e,cfg).show(board,cfg);
    }
    private void measure(int w,int h){
        frame.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.AT_MOST));
        frame.layout(0,0,w,frame.getMeasuredHeight());
    }
    private void verify(int w,int h,int left,int right,int bottom,boolean testEnter){
        WindowInsets.Builder builder=new WindowInsets.Builder();
        if(android.os.Build.VERSION.SDK_INT>=30){
            builder.setInsets(WindowInsets.Type.navigationBars(),Insets.of(left,0,right,bottom))
                .setInsets(WindowInsets.Type.ime(),Insets.of(0,0,0,h/2))
                .setInsets(WindowInsets.Type.statusBars(),Insets.of(0,64,0,0));
        }else builder.setSystemWindowInsets(Insets.of(left,64,right,bottom));
        WindowInsets insets=builder.build();
        frame.dispatchApplyWindowInsets(insets);
        measure(w,h);
        assertEquals(left,board.getLeft());assertEquals(w-right,board.getRight());
        assertEquals(0,board.getTop());
        assertEquals(bottom,frame.getHeight()-board.getBottom());
        assertEquals(0,frame.getPaddingTop());
        assertTrue(board.getHeight()>0);assertTrue(frame.getHeight()<=h);
        AccessibilityNodeProvider nodes=board.getAccessibilityNodeProvider();
        if(nodes!=null){
            Rect hit=new Rect();
            for(int i=0;;i++){
                AccessibilityNodeInfo node=nodes.createAccessibilityNodeInfo(i);
                if(node==null)break;
                node.getBoundsInParent(hit);
                assertTrue(node.getContentDescription()+" "+hit,hit.bottom<=board.getHeight()&&hit.top>=0);
                assertTrue(node.getContentDescription()+" "+hit,hit.left>=0&&hit.right<=board.getWidth());
            }
        }
        if(testEnter){
            presses.clear();
            tap(board.getRight()-35,board.getBottom()-30);
            assertEquals(Collections.singletonList("enter"),presses);
            if(bottom>0)tap(board.getRight()-35,board.getBottom()+bottom/2);
            if(right>0)tap(board.getRight()+right/2,board.getBottom()-30);
            assertEquals("a system button cannot activate a key",1,presses.size());
        }
        cases++;
    }
    private void tap(float x,float y){
        long now=android.os.SystemClock.uptimeMillis();
        for(int a=0;a<=1;a++){
            MotionEvent e=MotionEvent.obtain(now,now+7*a,a,x,y,0);
            frame.dispatchTouchEvent(e);e.recycle();
        }
    }
    private void discord(boolean bn){
        board.clearSession();cfg.set("bn",bn);
        EditorInfo e=new EditorInfo();e.inputType=TYPE_CLASS_TEXT;e.packageName=DiscordApi.PACKAGE;
        new Field(e,cfg).show(board,cfg);assertTrue(board.discordAllowed());
    }
    @Test public void everyFieldAndPanel(){
        int[] fields={TYPE_CLASS_TEXT,TYPE_CLASS_TEXT|TYPE_TEXT_FLAG_MULTI_LINE,
            TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_EMAIL_ADDRESS,TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_URI,
            TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_PASSWORD,TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_WEB_PASSWORD,
            TYPE_CLASS_TEXT|TYPE_TEXT_FLAG_NO_SUGGESTIONS,TYPE_CLASS_NUMBER,
            TYPE_CLASS_NUMBER|TYPE_NUMBER_VARIATION_PASSWORD,TYPE_CLASS_NUMBER|TYPE_NUMBER_FLAG_SIGNED|TYPE_NUMBER_FLAG_DECIMAL,
            TYPE_CLASS_PHONE,TYPE_CLASS_DATETIME,TYPE_NULL};
        for(boolean bn:new boolean[]{false,true}){
            for(int type:fields){
                field(type,bn);
                for(int bottom:new int[]{96,32,0,94})verify(720,1600,0,0,bottom,true);
            }
            field(TYPE_CLASS_TEXT,bn);
            for(String panel:new String[]{"tools","emoji","emoticons","edit","switch","clip","clipAdd","translate",
                    "theme","hand","height","gif","stickers","find","voice","reply"}){
                board.open(panel);
                verify(720,1600,0,0,94,false);
                verify(720,1600,0,0,0,false);
            }
            discord(bn);
            for(String panel:new String[]{"emoji","gif","stickers","discord","discordFind"}){
                board.open(panel);assertEquals(panel,board.panel());
                for(int bottom:new int[]{96,32,0})verify(720,1600,0,0,bottom,false);
            }
        }
        System.out.println("Field and panel inset cases: "+cases);
    }
    @Test @org.robolectric.annotation.Config(qualifiers="w800dp-h360dp-land-xhdpi")
    public void landscapeAndSides(){
        for(boolean bn:new boolean[]{true,false}){
            for(int type:new int[]{TYPE_CLASS_TEXT,TYPE_CLASS_PHONE,TYPE_CLASS_NUMBER}){
                field(type,bn);
                for(int height:new int[]{75,100,135}){
                    cfg.set("height",height);cfg.set("number",true);
                    board.resize();
                    verify(1600,720,96,0,0,true);
                    verify(1600,720,0,96,0,true);
                    verify(1600,720,0,0,68,true);
                }
            }
            discord(bn);
            for(String panel:new String[]{"discord","discordFind"}){
                board.open(panel);assertEquals(panel,board.panel());
                verify(1600,720,96,0,0,false);
                verify(1600,720,0,96,0,false);
                verify(1600,720,0,0,68,false);
            }
        }
        System.out.println("Landscape inset cases: "+cases);
    }
    @Test public void alreadyReservedSpace(){
        assertEquals(0,ImeFrame.remaining(96,96));
        assertEquals(0,ImeFrame.remaining(96,127));
        assertEquals(0,ImeFrame.remaining(0,96));
        assertEquals(64,ImeFrame.remaining(96,32));
        assertEquals(96,ImeFrame.remaining(96,0));
        assertEquals(96,ImeFrame.remaining(96,-50));
    }
    @Test public void parentPaddingAndCutout(){
        field(TYPE_CLASS_TEXT,true);
        // getLocationInWindow returns (0, 0) for every detached view, even one with a margin.
        // Use a real attached decor so the IME can subtract the parent's contribution.
        org.robolectric.android.controller.ActivityController<android.app.Activity> host=
                Robolectric.buildActivity(android.app.Activity.class).setup();
        FrameLayout parent=(FrameLayout)host.get().getWindow().getDecorView();
        parent.addView(frame,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        assertTrue(frame.isAttachedToWindow());
        WindowInsets.Builder builder=new WindowInsets.Builder();
        if(android.os.Build.VERSION.SDK_INT>=30){
            builder.setInsets(WindowInsets.Type.navigationBars(),Insets.of(0,0,0,96));
            builder.setInsets(WindowInsets.Type.displayCutout(),Insets.of(20,0,25,0));
        }else builder.setSystemWindowInsets(Insets.of(20,0,25,96));
        WindowInsets insets=builder.build();
        int width=View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY);
        int height=View.MeasureSpec.makeMeasureSpec(1600,View.MeasureSpec.EXACTLY);
        for(int reserved:new int[]{0,48,96,0}){
            parent.setPadding(20,0,10,reserved);
            parent.measure(width,height);parent.layout(0,0,720,1600);
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(frame,"adjust",
                    org.robolectric.util.ReflectionHelpers.ClassParameter.from(WindowInsets.class,insets));
            parent.measure(width,height);parent.layout(0,0,720,1600);
            assertEquals(20,frame.getLeft()+board.getLeft());
            assertEquals(720-25,frame.getLeft()+board.getRight());
            assertEquals(1600-96,frame.getTop()+board.getBottom());
        }
        parent.removeView(frame);
        host.pause().stop().destroy();
    }
    @Test public void referenceSize(){
        KeyMetrics uk=new KeyMetrics(1.6f,false,false,true,false,100,1280);
        KeyMetrics bd=new KeyMetrics(1.6f,true,false,true,false,100,1280);
        assertEquals(408,uk.height);assertEquals(455,bd.height);
        assertEquals(797,1280-75-uk.height);assertEquals(750,1280-75-bd.height);
    }
}
