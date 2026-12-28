package io.jora.keyboard;

import android.app.Activity;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.Duration;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk=30,qualifiers="w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class BrowseTest {
    private Config cfg;
    private Board board;
    private ActivityController<Activity> window;
    private final List<String> committed=new ArrayList<>();
    private Emoji data;
    @Before public void setup(){
        window=Robolectric.buildActivity(Activity.class).setup();
        Activity activity=window.get();
        cfg=new Config(activity);
        cfg.prefs.edit().clear().putBoolean("vibrate",false).apply();
        board=new Board(activity,cfg,new Clips(cfg,()->{}),new Board.Host(){
            public void press(String key,String value){committed.add(key+" "+value);}
            public void glide(Glide.Trace t){fail("unexpected glide");}
        });
        data=new Emoji(cfg);
    }
    @After public void done(){board.clearSession();window.pause().stop().destroy();}
    private void attach(){
        FrameLayout frame=new FrameLayout(window.get());frame.addView(board,new FrameLayout.LayoutParams(-1,-2));
        window.get().setContentView(frame);
        shadowOf(Looper.getMainLooper()).idle();
        layout();
    }
    private void layout(){measure(720,1600);}
    private void measure(int w,int limit){
        board.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(limit,View.MeasureSpec.AT_MOST));
        board.layout(0,0,w,board.getMeasuredHeight());
    }
    private static View find(View root,String label){
        if(label.equals(root.getContentDescription()))return root;
        if(root instanceof ViewGroup){
            ViewGroup g=(ViewGroup)root;
            for(int i=0;i<g.getChildCount();i++){
                View child=find(g.getChildAt(i),label);
                if(child!=null)return child;
            }
        }
        return null;
    }
    private View key(String label){View v=find(board,label);assertNotNull(label,v);return v;}
    private void click(String name){assertTrue(key(name).performClick());layout();}
    private EmojiPanel picker(){return ReflectionHelpers.getField(board,"picker");}
    private ListView list(){return ReflectionHelpers.getField(picker(),"list");}
    private void save(String name)throws IOException{
        String folder=System.getProperty("jora.shots");if(folder==null)return;
        Bitmap image=Bitmap.createBitmap(board.getWidth(),board.getHeight(),Bitmap.Config.ARGB_8888);
        board.draw(new Canvas(image));
        try(FileOutputStream f=new FileOutputStream(new File(folder,name+".png"))){
            assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,f));
        }finally{image.recycle();}
    }
    @Test public void independentOfKeyboardSizeLanguageAndPlacement(){
        assertEquals(621,ExpressionPanel.preferredHeight(576,1280,1.6f,false));
        assertEquals(1164,ExpressionPanel.preferredHeight(1080,2400,3f,false));
        assertEquals(490,ExpressionPanel.preferredHeight(1504,720,2f,true));
        assertEquals(1016,ExpressionPanel.preferredHeight(1600,2560,2f,false));
        board.setEmoji(data);
        for(int height:new int[]{75,100,135})for(int hand=0;hand<=3;hand++)for(boolean bn:new boolean[]{false,true}){
            board.bn=bn;cfg.set("height",height);cfg.set("hand",hand);
            cfg.set("number",height!=75);cfg.set("strip",hand!=1);
            board.resize();layout();int before=board.getHeight();
            for(String tab:new String[]{"emoji","gif","stickers","emoticons"}){
                board.open(tab);layout();assertEquals(tab,board.panel());
                assertEquals(776,board.getHeight());assertNull(board.getAccessibilityNodeProvider());
                View selected=key(tab.equals("gif")?"GIFs":Character.toUpperCase(tab.charAt(0))+tab.substring(1));
                assertTrue(selected.isSelected());
                View panel=board.getChildAt(board.getChildCount()-1);
                assertEquals(0,panel.getLeft());assertEquals(720,panel.getRight());assertEquals(776,panel.getHeight());
                assertEquals(96,key("Backspace").getHeight());
                measure(660,338);assertEquals(338,board.getHeight());assertEquals(660,panel.getWidth());
            }
            click("Back to keyboard");assertEquals(before,board.getHeight());assertEquals("",board.panel());
            assertEquals(hand,cfg.number("hand",0));assertEquals(height,cfg.number("height",0));
        }
    }
    private void touch(int action,long start,long elapsed,int x,int y){
        MotionEvent e=MotionEvent.obtain(start,start+elapsed,action,x,y,0);
        board.dispatchTouchEvent(e);e.recycle();
    }
    private int position(){
        return list().getFirstVisiblePosition()*90-list().getChildAt(0).getTop();
    }
    private Rect rect(View v){
        Rect r=new Rect(0,0,v.getWidth(),v.getHeight());board.offsetDescendantRectToMyCoords(v,r);return r;
    }
    @Test public void dragMovesBeforeReleaseAndFlingCrossesGroups()throws Exception{
        board.open("emoji");attach();
        assertEquals(0,list().getCount());
        board.setEmoji(data);layout();
        assertTrue(list().getCount()>100);
        save("browse-emoji");
        Rect bar=rect(key("Search emoji")),foot=rect(key("Backspace"));
        int start=position();
        long now=SystemClock.uptimeMillis();
        touch(MotionEvent.ACTION_DOWN,now,0,280,600);
        touch(MotionEvent.ACTION_MOVE,now,18,280,536);
        touch(MotionEvent.ACTION_MOVE,now,36,280,469);
        int first=position();assertTrue("Must move while finger is down",first>start);
        touch(MotionEvent.ACTION_MOVE,now,54,280,390);
        assertTrue(position()>first);int up=position();
        touch(MotionEvent.ACTION_UP,now,65,280,331);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(225));
        assertTrue("Release should coast",position()>up);
        assertTrue(committed.isEmpty());
        click("Flags");assertTrue(key("Flags").isSelected());assertTrue(list().getFirstVisiblePosition()>80);
        assertEquals(0,key("Smileys and emotions").getScrollX());
        assertTrue(rect(key("Flags")).intersect(new Rect(0,0,720,176)));
        save("browse-flags");
        click("People");assertTrue(key("People").isSelected());
        assertEquals(bar,rect(key("Search emoji")));assertEquals(foot,rect(key("Backspace")));
        save("browse-people");
        list().scrollListBy(-900);
        assertFalse(key("People").isSelected());assertTrue(committed.isEmpty());
        click("Emoji");assertEquals(0,list().getFirstVisiblePosition());
    }
    @Test public void slideToChooseToneAndHoldDelete(){
        board.setEmoji(data);board.open("emoji");attach();
        int start=position();
        Rect key=rect(key("thumbs up"));long t=SystemClock.uptimeMillis();
        touch(MotionEvent.ACTION_DOWN,t,0,key.centerX(),key.centerY());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700));layout();
        Rect tone=rect(key("👍🏿"));
        touch(MotionEvent.ACTION_MOVE,t,715,tone.centerX(),tone.centerY());
        touch(MotionEvent.ACTION_UP,t,745,tone.centerX(),tone.centerY());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        assertEquals(Collections.singletonList("glyph 👍🏿"),committed);
        assertEquals("Holding for a tone should never drag the grid",start,position());
        Rect delete=rect(key("Backspace"));t=SystemClock.uptimeMillis();
        touch(MotionEvent.ACTION_DOWN,t,0,delete.centerX(),delete.centerY());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));
        assertTrue(committed.size()>=3);
        touch(MotionEvent.ACTION_UP,t,900,delete.centerX(),delete.centerY());
        int released=committed.size();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
        assertEquals(released,committed.size());
    }
    @Test public void variantsOrdinaryTapsAndSearch()throws Exception{
        board.setEmoji(data);board.open("emoji");attach();
        View anchor=key("thumbs up");assertTrue(anchor.performLongClick());layout();
        save("browse-variants");click("👍🏽");
        assertEquals(Collections.singletonList("glyph 👍🏽"),committed);
        assertEquals("👍🏽",cfg.get("recent",""));assertEquals("emoji",board.panel());
        assertTrue(key("thumbs up").performLongClick());layout();
        assertTrue(board.goBack());assertEquals("emoji",board.panel());assertNull(find(board,"👍🏻"));
        click("Smileys and emotions");
        Rect r=rect(key("grinning face"));long t=SystemClock.uptimeMillis();
        touch(MotionEvent.ACTION_DOWN,t,0,r.centerX(),r.centerY());
        touch(MotionEvent.ACTION_UP,t,30,r.centerX(),r.centerY());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        assertEquals("glyph 😀",committed.get(1));
        click("Backspace");assertEquals("del ",committed.get(2));
        click("Search emoji");assertEquals("find",board.panel());
        ReflectionHelpers.setField(board,"search","বাংলাদেশ");
        board.open("emoji");layout();assertTrue(list().getCount()>0);
        assertEquals("🇧🇩",data.list(0,"বাংলাদেশ",false).get(0).glyph);
        click("Clear search");assertNotNull(key("Recently used"));assertEquals(3,committed.size());
        click("Back to keyboard");assertEquals("",board.panel());
    }
    @Test public void textEmoticonsAndPrivateMode()throws Exception{
        assertEquals(15,data.textCategories.size());
        for(int i=1;i<15;i++)assertEquals(32,data.emoticons(i,false).size());
        board.setEmoji(data);board.open("emoji");attach();
        click("Emoticons");assertEquals(0,key("Classic").getScrollX());
        save("browse-classic");click(":-)");click("Shruggie");
        save("browse-shrugs");click("¯\\_(ツ)_/¯");
        assertEquals(Arrays.asList("glyph :-)","glyph ¯\\_(ツ)_/¯"),committed);
        assertEquals("¯\\_(ツ)_/¯",data.emoticons(0,false).get(0).glyph);
        click("Emoji");click("Emoticons");assertNotNull(key("Recently used"));
        String history=cfg.get("recentTextFaces","");
        board.noData=true;board.bn=true;board.open("emoticons");layout();
        assertNull(find(board,"GIFs"));assertNull(find(board,"Stickers"));assertNull(find(board,"Recently used"));
        click(":^)");assertEquals(history,cfg.get("recentTextFaces",""));
        click("Emoji");assertNull(find(board,"Recently used"));
        click("grinning face");assertEquals("",cfg.get("recent",""));
        save("browse-private");
    }
}
