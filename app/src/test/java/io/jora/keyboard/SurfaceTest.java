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
