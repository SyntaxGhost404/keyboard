package io.jora.keyboard;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Exercise actual Android views, image decoders and content handoff without network in CI.
 * An optional local Tenor capture can replace synthetic thumbnails during visual QA. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk=30,qualifiers="w360dp-h752dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class MediaTest {
    private static final String CAPTURES=System.getenv("JORA_TENOR_CAPTURES");
    private static final byte[] GIF=java.util.Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw==");
    private Config cfg;
    private Context ctx;
    private Board board;
    private TenorPanel panel;
    private TenorHistory history;
    private ActivityController<Activity> window;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final AtomicInteger connects=new AtomicInteger();
    private final Sink sink=new Sink();
    private final class Sink implements Board.Host {
        String[] types={"image/*"};
        TenorImages.Attachment last;
        TenorPage.Result item;
        int count;
        public void press(String cmd,String value){}
        public void glide(Glide.Trace trace){}
        public String[] mediaTypes(){return types;}
        public boolean insertMedia(TenorPage.Result card,TenorImages.Attachment data){count++;last=data;item=card;return true;}
    }
    @Before public void setup(){
        ctx=RuntimeEnvironment.getApplication();cfg=new Config(ctx);
        cfg.prefs.edit().clear().putBoolean("vibrate",false).apply();
        history=new TenorHistory(ctx);history.clear();TenorClient.clear(ctx.getCacheDir());
        TenorProvider.clear(ctx);
    }
    @After public void finish(){
        if(board!=null)board.clearSession();
        if(window!=null)window.pause().stop().destroy();
        TenorClient.clear(ctx.getCacheDir());history.clear();TenorProvider.clear(ctx);
    }
    private static TenorPage.Result result(boolean sticker,String id){
        return new TenorPage.Result(id,"Sunrise","https://tenor.com/view/sun-gif-"+id,
                "https://media.tenor.com/images/"+id+(sticker?".webp":".gif"),sticker,1);
    }
    private static byte[] webp(){
        Bitmap b=Bitmap.createBitmap(18,14,Bitmap.Config.ARGB_8888);
        b.eraseColor(0x880088ff);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        assertTrue(b.compress(Bitmap.CompressFormat.WEBP_LOSSLESS,100,out));b.recycle();
        return out.toByteArray();
    }
    private static String cards(boolean sticker){
        StringBuilder s=new StringBuilder();
        for(int i=0;i<24;i++){
            TenorPage.Result item=result(sticker,""+(i+10));
            s.append("<figure data-index=\"").append(i).append("\" data-width=\"220\" data-height=\"180\"><a href=\"")
                .append(Uri.parse(item.link).getPath()).append("\"><div class=\"").append(sticker?"Sticker":"Gif")
                .append("\"><img src=\"").append(item.preview).append("\" alt=\"Sunrise ").append(i).append("\"></div></a></figure>");
        }
        return s.toString();
    }
    private byte[] fixture(String url,boolean media,int limit,String language)throws IOException{
        connects.incrementAndGet();
        if(media)return url.endsWith(".webp")?webp():GIF;
        if(url.startsWith("https://tenor.com/view/"))
            return ("<meta property=\"og:image\" content=\"https://media1.tenor.com/m/sun.gif\">"+
                    "<img src=\"https://media.tenor.com/m/alpha.gif\" fetchpriority=\"high\">").getBytes(StandardCharsets.UTF_8);
        return cards(url.contains("format=stickers")).getBytes(StandardCharsets.UTF_8);
    }
    private void layout(){
        board.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1504,View.MeasureSpec.AT_MOST));
        board.layout(0,0,720,board.getMeasuredHeight());
    }
    private void settle(){
        shadowOf(Looper.getMainLooper()).idle();layout();shadowOf(Looper.getMainLooper()).idle();layout();
    }
    private void show(boolean sticker,boolean bangla,String query,TenorClient.Source source)throws Exception{
        window=Robolectric.buildActivity(Activity.class).setup();
        Activity activity=window.get();board=new Board(activity,cfg,new Clips(cfg,()->{}),sink);
        board.bn=bangla;board.mediaBrowse(sticker,query);
        TenorPanel old=ReflectionHelpers.getField(board,"media");old.dispose();board.removeView(old);
        panel=new TenorPanel(board,cfg,new KeyArt(activity),sticker,query,sink,source);
        board.addView(panel,new FrameLayout.LayoutParams(-1,-1));ReflectionHelpers.setField(board,"media",panel);
        FrameLayout frame=new FrameLayout(activity);frame.addView(board,new FrameLayout.LayoutParams(-1,-2));
        activity.setContentView(frame);settle();
        assertTrue(panel.isAttachedToWindow());
        await(panel,"request");settle();
    }
    private void await(Object target,String name)throws Exception{
        Future<?> f=ReflectionHelpers.getField(target,name);if(f!=null)f.get(35,TimeUnit.SECONDS);
    }
    private List<ImageView> cells(){return ReflectionHelpers.getField(panel,"tiles");}
    private void loaded()throws Exception{
        settle();
        assertTrue("Tenor result cards missing",cells().size()>=10);
        for(ImageView v:cells())await(v,"work");settle();
        long count=cells().stream().filter(v->v.getDrawable()!=null).count();
        System.out.println("Visible Tenor previews decoded "+count+" / "+cells().size());
        assertTrue("Preview never loaded",count>0);
        assertTrue("Offscreen cards should stay idle",count<cells().size());
        assertNotNull(cells().get(0).getDrawable());
    }
    private View maybe(View root,String label){
        if(label.equals(root.getContentDescription()))return root;
        if(root instanceof ViewGroup){
            ViewGroup g=(ViewGroup)root;
            for(int i=0;i<g.getChildCount();i++){
                View v=maybe(g.getChildAt(i),label);if(v!=null)return v;
            }
        }
        return null;
    }
    private View button(String label){
        View v=maybe(board,label);assertNotNull(label,v);return v;
    }
    private void save(String filename)throws Exception{
        String folder=System.getProperty("jora.shots");if(folder==null)return;
        settle();
        Bitmap bitmap=Bitmap.createBitmap(board.getWidth(),board.getHeight(),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);board.draw(canvas);
        try(FileOutputStream out=new FileOutputStream(new File(folder,filename+".png"))){
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{bitmap.recycle();}
    }
    @Test public void offlineExpressionAndBilingualCompletions()throws Exception{
        TenorHints hints=TenorHints.get(ctx);
        assertTrue(hints.complete("good m").contains("good morning"));
        assertTrue(hints.complete("happy b").contains("happy birthday"));
        assertTrue(hints.complete("ধন্য").contains("ধন্যবাদ"));
        assertTrue(hints.complete("ধন্যবাদ").contains("thank you"));
        assertTrue(hints.complete("☕").contains("coffee"));
        assertTrue(hints.reactions(ctx,"অনেক ধন্যবাদ").contains("thank you so much"));
        assertTrue(hints.reactions(ctx,"শুভ সকাল").contains("good morning"));
        assertEquals(0,connects.get());
    }
    @Test public void grantsAreReadOnlyScopedAndExpire()throws Exception{
        Uri uri=TenorProvider.stage(ctx,GIF);
        TenorProvider p=Robolectric.setupContentProvider(TenorProvider.class,"io.jora.keyboard.tenor");
        assertEquals("image/gif",p.getType(uri));
        try(Cursor c=p.query(uri,null,null,null,null)){
            assertTrue(c.moveToFirst());assertEquals(GIF.length,c.getLong(c.getColumnIndexOrThrow(OpenableColumns.SIZE)));
            assertTrue(c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)).endsWith(".gif"));
        }
        try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(p.openFile(uri,"r"))){
            assertArrayEquals(GIF,in.readAllBytes());
        }
        for(String mode:new String[]{"w","rw","rwt","wa"})try{p.openFile(uri,mode);fail();}catch(FileNotFoundException expected){}
        for(String path:new String[]{"..%2Fsecret","..%2Ftenor_cache%2Fa.img","hello.png",uri.getLastPathSegment()+"?extra=1","a/b.gif"}){
            Uri bad=Uri.parse("content://io.jora.keyboard.tenor/"+path);
            assertNull(p.getType(bad));try{p.openFile(bad,"r");fail();}catch(FileNotFoundException expected){}
        }
        File file=new File(new File(ctx.getCacheDir(),"tenor_out"),uri.getLastPathSegment());
        assertTrue(file.setLastModified(System.currentTimeMillis()-2*TenorClient.DAY));
        try{p.openFile(uri,"r");fail();}catch(FileNotFoundException expected){}
        try{TenorProvider.stage(ctx,"not an image".getBytes(StandardCharsets.UTF_8));fail();}catch(IOException expected){}
    }
    @Test public void mimeNegotiationAndPngFallback()throws Exception{
        assertEquals("image/gif",TenorImages.format(false,new String[]{"image/*"}));
        assertEquals("image/webp",TenorImages.format(true,new String[]{"image/*"}));
        assertEquals("image/gif",TenorImages.format(true,new String[]{"image/gif"}));
        assertEquals("",TenorImages.format(false,new String[]{"image/png"}));
        assertEquals("",TenorImages.format(false,null));
        try(TenorClient client=new TenorClient(ctx.getCacheDir(),false,this::fixture)){
            for(String mime:new String[]{"image/webp","image/gif","image/png"}){
                TenorImages.Attachment share=TenorImages.prepare(ctx,client,result(true,"12"),new String[]{mime});
                assertEquals(mime,share.mime);
                File out=new File(new File(ctx.getCacheDir(),"tenor_out"),share.uri.getLastPathSegment());
                assertEquals(mime,TenorClient.mime(Files.readAllBytes(out.toPath())));
            }
        }
    }
    @Test public void favouriteRecentAndInsertion()throws Exception{
        show(false,false,"",this::fixture);loaded();
        assertTrue(cells().get(0).performLongClick());settle();
        button("Add favourite").performClick();assertEquals(1,history.list(false,true).size());
        assertEquals(0,history.list(true,true).size());assertEquals(0,sink.count);
        button("Favourite GIFs").performClick();settle();assertEquals(1,cells().size());
        cells().get(0).performClick();await(panel,"transfer");settle();
        assertEquals(1,sink.count);assertEquals("image/gif",sink.last.mime);
        assertEquals(1,history.list(false,false).size());assertEquals("",board.panel());
        for(int i=0;i<41;i++)history.change(result(false,""+(i+100)),false,true);
        assertEquals(36,history.list(false,false).size());
        history.change(result(false,"139"),false,true);
        assertEquals("139",history.list(false,false).get(0).id);
    }
    @Test public void textOnlyAppUsesExplicitLink()throws Exception{
        sink.types=new String[0];show(true,true,"ধন্যবাদ",this::fixture);loaded();
        cells().get(0).performClick();settle();assertEquals(0,sink.count);
        assertNotNull(button("Insert link"));assertNull(maybe(board,"Insert sticker"));
        button("Insert link").performClick();assertEquals(1,sink.count);assertNull(sink.last);
        assertTrue(sink.item.link.startsWith(TenorPage.HOME));assertTrue(sink.item.sticker);
    }
    @Test public void leavingTheEditorPreventsDelayedInsertion()throws Exception{
        CountDownLatch opened=new CountDownLatch(1),resume=new CountDownLatch(1);
        show(false,false,"sun",(url,media,limit,locale)->{
            if(url.contains("/view/")){
                opened.countDown();
                try{resume.await(10,TimeUnit.SECONDS);}catch(InterruptedException ignored){}
            }
            return fixture(url,media,limit,locale);
        });
        loaded();cells().get(0).performClick();assertTrue(opened.await(20,TimeUnit.SECONDS));
        board.clearSession();resume.countDown();
        ExecutorService jobs=ReflectionHelpers.getField(panel,"actions");
        assertTrue(jobs.awaitTermination(20,TimeUnit.SECONDS));settle();
        assertEquals(0,sink.count);assertTrue(history.list(false,false).isEmpty());
    }
    @Test public void failedRequestCanRetry()throws Exception{
        AtomicInteger first=new AtomicInteger();
        show(false,false,"hello",(url,media,limit,locale)->{
            if(first.incrementAndGet()==1)throw new IOException();
            return fixture(url,media,limit,locale);
        });
        button("Couldn’t load Tenor. Tap to retry").performClick();await(panel,"request");loaded();
        button("Search GIFs").performClick();settle();assertEquals("gifFind",board.panel());
        assertEquals("hello",ReflectionHelpers.getField(board,"search"));
        save("tenor-search");
    }
    private Rect bounds(View v){
        Rect r=new Rect(0,0,v.getWidth(),v.getHeight());board.offsetDescendantRectToMyCoords(v,r);
        return r;
    }
    @Test public void recentSectionsDoNotDependOnNetwork()throws Exception{
        history.change(result(false,"1234"),false,true);
        show(false,false,"",(url,media,limit,lang)->{
            if(media)return GIF;
            throw new IOException("Offline");
        });
        assertEquals(1,cells().size());assertNotNull(button("Recent GIFs"));
        assertTrue(cells().get(0).performLongClick());settle();
        button("Remove recent").performClick();await(panel,"request");settle();
        assertTrue(history.list(false,false).isEmpty());
        assertTrue(cells().isEmpty());
        assertNotNull(button("Couldn’t load Tenor. Tap to retry"));
    }
    @Test public void homeMatchesReferenceCardsAndKeepsChromeFixed()throws Exception{
        for(boolean sticker:new boolean[]{false,true}){
            TenorClient.Source source=this::fixture;
            String label=sticker?"Stickers":"GIFs";
            String pageName=sticker?"hello-only-stickers.html":"hello-only-gifs.html";
            byte[] html=CAPTURES==null?cards(sticker).getBytes(StandardCharsets.UTF_8):
                    Files.readAllBytes(new File(CAPTURES,pageName).toPath());
            TenorPage page=TenorPage.parse(new String(html,StandardCharsets.UTF_8),sticker);
            Map<String,File> files=new HashMap<>();
            if(CAPTURES!=null){
                for(TenorPage.Result item:page.items)files.put(item.preview,new File(CAPTURES,"samples/"+item.id+".image"));
                source=(url,media,limit,locale)->media?Files.readAllBytes(files.get(url).toPath()):html;
            }
            int count=sticker?5:6;
            for(int i=count-1;i>=0;i--)history.change(page.items.get(sticker&&i==4?6:i),false,true);
            show(sticker,false,"",source);loaded();
            assertEquals("Already displayed results should be skipped in Trending",page.items.size(),cells().size());
            assertEquals(776,board.getHeight());
            Rect top=bounds(button("Search "+label)),bottom=bounds(button("Backspace"));
            assertEquals(new Rect(16,16,624,88),top);
            assertEquals(680,bottom.top);assertEquals(776,bottom.bottom);
            Rect first=bounds(cells().get(0)),second=bounds(cells().get(1));
            assertEquals(24,first.left);assertEquals(sticker?174:178,first.top);
            assertEquals(sticker?162:328,first.width());
            assertEquals(sticker?8:16,second.left-first.right);
            if(sticker)assertEquals(first.width(),first.height());
            save(sticker?"browse-stickers":"browse-gifs");
            ScrollView scroll=ReflectionHelpers.getField(panel,"scroll");
            scroll.scrollTo(0,1700);settle();assertTrue(scroll.getScrollY()>400);
            assertEquals(top,bounds(button("Search "+label)));
            assertEquals(bottom,bounds(button("Backspace")));
            assertNull(cells().get(0).getDrawable());
            button("Recent "+label).performClick();settle();
            assertEquals(count,cells().size());assertEquals(0,scroll.getScrollY());
            assertTrue(board.goBack());await(panel,"request");settle();
            assertTrue(cells().size()>count);
            if(!sticker){finish();setup();}
        }
    }
    @Test public void observedTenorPagesAndAnimatedMedia()throws Exception{
        Assume.assumeTrue(CAPTURES!=null);
        for(boolean sticker:new boolean[]{false,true}){
            File base=new File(CAPTURES);
            String filename=sticker?"hello-only-stickers.html":"hello-only-gifs.html";
            byte[] html=Files.readAllBytes(new File(base,filename).toPath());
            TenorPage page=TenorPage.parse(new String(html,StandardCharsets.UTF_8),sticker);
            Map<String,File> files=new HashMap<>();
            for(TenorPage.Result item:page.items)files.put(item.preview,new File(base,"samples/"+item.id+".image"));
            cfg.set("theme",sticker?1:2);
            show(sticker,sticker,"hello",(url,media,limit,locale)->{
                if(media)return Files.readAllBytes(files.get(url).toPath());
                return html;
            });
            loaded();assertEquals(49,cells().size());
            assertTrue(cells().get(0).getDrawable() instanceof Animatable);
            assertTrue(((Animatable)cells().get(0).getDrawable()).isRunning());
            save(sticker?"tenor-stickers":"tenor-gifs");
            cells().get(0).performLongClick();settle();
            ImageView big=ReflectionHelpers.getField(panel,"large");await(big,"work");
            settle();assertNotNull(big.getDrawable());assertFalse(((Animatable)cells().get(0).getDrawable()).isRunning());
            save(sticker?"tenor-sticker-hold":"tenor-gif-hold");
            assertTrue(board.goBack());settle();assertTrue(((Animatable)cells().get(0).getDrawable()).isRunning());
            if(!sticker){finish();setup();}
        }
    }
}
