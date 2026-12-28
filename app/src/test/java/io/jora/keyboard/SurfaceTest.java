package io.jora.keyboard;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk=30,qualifiers="w360dp-h752dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SurfaceTest {
    private File folder;
    @Before public void ready(){
        String path=System.getProperty("jora.shots");
        folder=path==null?null:new File(path);
    }
    private void save(String name,View view,int w,int max,boolean exact)throws Exception{
        view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(max,exact?View.MeasureSpec.EXACTLY:View.MeasureSpec.AT_MOST));
        int h=view.getMeasuredHeight();
        assertTrue(h>0&&h<=max);
        view.layout(0,0,w,h);
        Bitmap pixels=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(pixels);canvas.drawColor(Studio.PAPER);
        view.draw(canvas);
        if(folder!=null){
            try(FileOutputStream file=new FileOutputStream(new File(folder,name+".png"))){
                assertTrue(pixels.compress(Bitmap.CompressFormat.PNG,100,file));
            }
        }
        pixels.recycle();
    }
    @Test public void boards()throws Exception{
        Context ctx=RuntimeEnvironment.getApplication();Config c=new Config(ctx);
        c.prefs.edit().clear().apply();
        Board board=new Board(ctx,c,new Clips(c,()->{}),new Board.Host(){
            public void press(String cmd,String data){}
            public void glide(Glide.Trace t){}
        });
        board.upper=true;
        save("uk",board,720,1504,false);
        assertTrue(board.getAccessibilityNodeProvider().createAccessibilityNodeInfo(-1).getChildCount()>30);
        board.upper=false;
        board.setChoices(Arrays.asList(new Board.Choice("teh","raw"),new Board.Choice("the","correct"),
                new Board.Choice("ten","word"),new Board.Choice("tea","word")),true);
        save("english",board,720,1504,false);
        board.bn=true;board.resize();board.prefix="ব";
        board.setChoices(Arrays.asList(new Board.Choice("ব","raw"),new Board.Choice("বাংলা","word"),
                new Board.Choice("বাংলাদেশ","word")),false);
        save("bd",board,720,1504,false);
        c.set("theme",2);board.resize();board.prefix="";
        board.setChoices(Collections.emptyList(),false);
        save("bd-night",board,720,1504,false);
        board.bn=false;c.set("theme",1);board.resize();
        board.setEmoji(new Emoji(c));
        for(String name:new String[]{"tools","edit","switch","clip","theme","emoji","gif","stickers","height","hand","find"}){
            board.open(name);save("tools-"+name,board,720,1504,false);
        }
        board.closePanel();
        for(int i=0;i<4;i++){c.set("hand",i);c.set("number",true);board.resize();save("hand-"+i,board,640,1280,false);}
    }
    private View labelled(View root,String text){
        if(text.contentEquals(root.getContentDescription()==null?"":root.getContentDescription()))return root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                View found=labelled(group.getChildAt(i),text);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private void click(View root,String caption){
        View target=labelled(root,caption);
        assertNotNull(caption,target);assertTrue(caption,target.performClick());
    }
    @Test public void clips()throws Exception{
        Context app=RuntimeEnvironment.getApplication();
        Config cfg=new Config(app);
        cfg.prefs.edit().clear().putBoolean("vibrate",false).putBoolean("history",true).apply();
        Clips clips=new Clips(cfg,()->{});
        String first="Please send me the updated route before you leave.\nI’ll meet you at the station.";
        String second="বিকেল পাঁচটায় দেখা হবে। পৌঁছে আমাকে একটা মেসেজ দিও।";
        String fixed="On my way!";
        String expired="Expired example";
        long now=System.currentTimeMillis();
        SharedPreferences store=app.getSharedPreferences("clips",0);
        store.edit().clear().putString("c"+now,first).putString("c"+(now-10),second)
                .putString("p"+(now-20),fixed).putString("c"+(now-Clips.LIFETIME-5),expired).apply();
        List<String> typed=new ArrayList<>();
        Board b=new Board(app,cfg,clips,new Board.Host(){
            public void press(String cmd,String data){if("pasteText".equals(cmd))typed.add(data);}
            public void glide(Glide.Trace t){}
        });
        b.open("clip");
        save("clip-cards",b,720,1504,false);
        assertEquals(3,clips.recent().size());
        assertNull(labelled(b,expired));assertNull(labelled(b,"Pin"));assertNull(labelled(b,"Delete"));
        assertTrue(((TextView)((ViewGroup)labelled(b,first)).getChildAt(0)).getLineCount()>=3);
        click(b,second);assertEquals(Collections.singletonList(second),typed);
        assertTrue(labelled(b,first).performLongClick());
        save("clip-actions",b,720,1504,false);
        assertNotNull(labelled(b,"Paste"));assertNotNull(labelled(b,"Delete"));
        click(b,"Pin");
        assertTrue(clips.recent().stream().anyMatch(e->e.pinned&&first.equals(e.text)));
        save("clip-pinned",b,720,1504,false);
        assertTrue(labelled(b,fixed).performLongClick());save("clip-unpin",b,720,1504,false);
        click(b,"Unpin");
        assertTrue(clips.recent().stream().anyMatch(e->!e.pinned&&fixed.equals(e.text)));
        click(b,"Edit clipboard");click(b,fixed);click(b,second);
        save("clip-select",b,720,1504,false);
        click(b,"Pin selected clips");
        assertEquals(3,clips.recent().size());assertTrue(clips.recent().stream().allMatch(e->e.pinned));
        save("clip-reflow",b,720,1504,false);
        assertTrue(labelled(b,second).performLongClick());click(b,"Delete");
        assertEquals(2,clips.recent().size());assertNull(labelled(b,second));
        click(b,"Edit clipboard");click(b,"Add clip");assertEquals("clipAdd",b.panel());
        save("clip-compose",b,720,1504,false);
        assertTrue(b.goBack());assertEquals("clip",b.panel());
        click(b,"Turn off clipboard history");assertFalse(cfg.yes("history"));
        assertNotNull(labelled(b,first));
        b.closePanel();b.noData=true;b.open("clip");
        assertEquals("",b.panel());assertNull(labelled(b,first));
        clips.stop();clips.clear();
    }
    @Test @org.robolectric.annotation.Config(qualifiers="w360dp-h800dp-256dpi")
    public void referencePhone()throws Exception{
        Context app=RuntimeEnvironment.getApplication();Config cfg=new Config(app);cfg.prefs.edit().clear().apply();
        Board b=new Board(app,cfg,new Clips(cfg,()->{}),new Board.Host(){
            public void press(String cmd,String data){}
            public void glide(Glide.Trace t){}
        });
        ImeFrame frame=new ImeFrame(app,b,Board.palette(cfg)[0]);
        frame.dispatchApplyWindowInsets(new WindowInsets.Builder()
                .setInsets(WindowInsets.Type.navigationBars(),android.graphics.Insets.of(0,0,0,75)).build());
        b.upper=true;
        save("ref-english",frame,576,1280,false);
        assertEquals(408,b.getHeight());assertEquals(483,frame.getHeight());
        b.upper=false;b.bn=true;b.resize();
        save("ref-bangla",frame,576,1280,false);
        assertEquals(455,b.getHeight());assertEquals(530,frame.getHeight());
        b.bn=false;b.input=Board.NUMBER;b.decimal=b.signed=true;b.action="next";b.resize();
        save("ref-numeric",frame,576,1280,false);
        assertEquals(75,frame.getHeight()-b.getHeight());
    }
    @Test public void companion()throws Exception{
        Context app=RuntimeEnvironment.getApplication();
        new Config(app).prefs.edit().clear().apply();
        for(String name:new String[]{"start","home","typing","practice","privacy","appearance","languages","feedback","dictionary","apps","voice","about","help","setup"}){
            String route=name.equals("start")?"home":name;
            if(name.equals("home"))Settings.Secure.putString(app.getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD,app.getPackageName()+"/.JoraService");
            Intent intent=new Intent(app,HomeActivity.class).putExtra("page",route);
            try(ActivityController<HomeActivity> controller=Robolectric.buildActivity(HomeActivity.class,intent).setup()){
                Activity a=controller.get();
                View root=a.findViewById(android.R.id.content);
                shadowOf(Looper.getMainLooper()).idle();
                save("app-"+name,root,720,1360,true);
            }
        }
    }
}
