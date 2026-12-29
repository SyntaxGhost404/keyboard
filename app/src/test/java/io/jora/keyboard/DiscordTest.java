package io.jora.keyboard;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Animatable;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static io.jora.keyboard.DiscordApi.*;

/** Offline API, storage, editor routing and native rendering checks. No Discord account needed. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk=30,qualifiers="w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class DiscordTest {
    private static final String TROPHY="940712966213496842";
    private static final String LINK="https://cdn.discordapp.com/emojis/"+TROPHY+".webp?size=48&animated=true";
    private static final String SAMPLE="fixture.local.only";
    private static final String REST="https://discord.com/api/v10/";
    private static final String SERVERS="[{\"id\":\"20\",\"name\":\"After Hours\"},{\"id\":\"25\",\"name\":\"No emoji\"},{\"id\":\"30\",\"name\":\"ঢাকা ক্লাব\"}]";
    private static final String FIRST="[{\"id\":\""+TROPHY+"\",\"name\":\"PepeTrophy\",\"animated\":true},{\"id\":\"52\",\"name\":\"Waves\"}]";
    private static final String LAST="[{\"id\":\"53\",\"name\":\"Smile\"}]";
    private static byte[] bytes(String value){return value.getBytes(StandardCharsets.UTF_8);}
    private Context app;
    private Config cfg;
    private SharedPreferences prefs;
    private final AtomicLong now=new AtomicLong(1800000000000L);
    private final AtomicInteger hits=new AtomicInteger(),downloads=new AtomicInteger();
    private final List<String> paths=new CopyOnWriteArrayList<>(),mediaPaths=new CopyOnWriteArrayList<>();
    private final List<String> inserted=new ArrayList<>();
    private boolean accept=true;
    private volatile String servers=SERVERS,first=FIRST,last=LAST;
    private volatile int failure,failingServer;
    private byte[] sample,legacySample;
    private byte[][] pictures;
    private DiscordLibrary library;
    private final DiscordVault vault=new DiscordVault(){
        private final SecretKey test=new SecretKeySpec(new byte[32],"AES");
        @Override SecretKey key(boolean create){return test;}
        @Override void erase(){}
    };
    private Board board;
    private ActivityController<Activity> window;

    @Before public void start(){
        app=RuntimeEnvironment.getApplication();cfg=new Config(app);
        cfg.prefs.edit().clear().putBoolean("vibrate",false).putInt("theme",2).apply();
        prefs=app.getSharedPreferences("discord",Context.MODE_PRIVATE);prefs.edit().clear().apply();
        use(new DiscordApi(this::response));
    }
    private void use(DiscordApi api){
        if(library!=null)shutdown(library);
        library=new DiscordLibrary(app,api,vault,now::get);
        ReflectionHelpers.setStaticField(DiscordLibrary.class,"instance",library);
    }
    private void shutdown(DiscordLibrary lib){
        ExecutorService worker=ReflectionHelpers.getField(lib,"worker");worker.shutdownNow();
    }
    @After public void end()throws Exception{
        if(window!=null){board.clearSession();window.pause().stop().destroy();}
        library.disconnect();await();shutdown(library);
        ReflectionHelpers.setStaticField(DiscordLibrary.class,"instance",null);
    }
    private void idle(){shadowOf(Looper.getMainLooper()).idle();}
    private void await()throws Exception{
        Future<?> task=ReflectionHelpers.getField(library,"task");
        if(task!=null)task.get(30,TimeUnit.SECONDS);idle();
    }
    private byte[] response(String url,String auth,int max)throws IOException{
        if(url.startsWith("https://cdn.discordapp.com/emojis/")){
            assertNull(auth);assertEquals(1024*1024,max);downloads.incrementAndGet();mediaPaths.add(url);
            if(LINK.equals(url)&&sample!=null)return sample;
            if(url.endsWith(TROPHY+".gif?size=48")&&legacySample!=null)return legacySample;
            if(pictures!=null)return pictures[Math.floorMod(url.hashCode(),pictures.length)];
            throw new IOException("Offline fixture");
        }
        assertTrue(url.startsWith(REST));assertTrue(auth.equals(SAMPLE)||auth.equals("replacement"));
        String path=url.substring(REST.length());paths.add(path);hits.incrementAndGet();
        if(failure!=0&&(failingServer==0||path.startsWith("guilds/"+failingServer+"/")))throw new Failure(failure,2500);
        if(path.equals("users/@me/guilds?limit=200"))return bytes(servers);
        if(path.equals("guilds/20/emojis"))return bytes(first);
        if(path.equals("guilds/25/emojis"))return bytes("[]");
        if(path.equals("guilds/30/emojis"))return bytes(last);
        throw new AssertionError("Unknown path "+path);
    }
    private void connect()throws Exception{
        assertTrue(library.connect(SAMPLE));await();
        assertTrue(library.state().connected());assertFalse(library.state().busy);
        assertFalse(library.state().status,library.state().problem);
    }
    private DiscordCatalogue catalogue(){return library.state().catalogue;}
    private List<Face> recent(){return library.recent(library.state());}

    @Test public void linksPaginationAndCredentials()throws Exception{
        assertEquals("",authorization("a\r\nInjected: abc"));
        assertEquals("",authorization("some token"));assertEquals("",authorization("  "));
        assertEquals(SAMPLE,authorization("  \""+SAMPLE+"\" "));
        assertEquals("Bearer abc",authorization("bearer abc"));
        assertEquals("Bot abc",authorization("Bot abc"));
        assertEquals(1251,retryAfter("1.251","{}"));assertEquals(2500,retryAfter(null,"{\"retry_after\":2.5}"));
        assertEquals(60000,retryAfter("n/a","unreadable"));
        Face trophy=new Face(TROPHY,"PepeTrophy",true);
        assertEquals(LINK,trophy.link());assertEquals(LINK,trophy.preview(false));
        assertTrue(trophy.preview(true).endsWith(".gif?size=48"));
        assertEquals("https://cdn.discordapp.com/emojis/52.webp?size=48",new Face("52","Still",false).link());
        assertThrows(IllegalArgumentException.class,()->new Face("../../../","bad",true));
        assertThrows(IOException.class,()->library.api.emojis(SAMPLE,"20/../../users"));
        AtomicInteger pages=new AtomicInteger();
        DiscordApi paged=new DiscordApi((url,auth,max)->{
            assertEquals(SAMPLE,auth);
            if(pages.incrementAndGet()==1){
                assertEquals(REST+"users/@me/guilds?limit=200",url);
                StringJoiner result=new StringJoiner(",","[","]");
                for(int i=200;i>=1;i--)result.add("{\"id\":\""+i+"\",\"name\":\"Server\"}");
                return bytes(result.toString());
            }
            assertEquals(REST+"users/@me/guilds?limit=200&after=200",url);
            return bytes("[{\"id\":\"200\",\"name\":\"Same\"},{\"id\":\"201\",\"name\":\"Another\"}]");
        });
        assertEquals(201,paged.guilds(SAMPLE).size());assertEquals(2,pages.get());
        assertEquals(2,new DiscordApi((url,auth,max)->bytes(FIRST)).emojis(SAMPLE,"20").size());
        assertThrows(IOException.class,()->new DiscordApi((u,a,m)->bytes("{}")).guilds(SAMPLE));
        assertThrows(IOException.class,()->new DiscordApi((u,a,m)->bytes("[{\"name\":\"invalid\"}]")).emojis(SAMPLE,"20"));
    }
    @Test public void cacheAcrossColdStartPartialFailureAndDeparture()throws Exception{
        assertFalse(library.connect("invalid input"));connect();
        assertEquals(4,hits.get());assertEquals(3,catalogue().servers.size());
        assertEquals(2,catalogue().nonempty);assertEquals(3,catalogue().byId.size());
        assertFalse(prefs.getAll().toString().contains(SAMPLE));
        String sealed=prefs.getString("credential",""),profile=library.state().profile;
        assertEquals(SAMPLE,vault.open(sealed,profile));
        assertThrows(java.security.GeneralSecurityException.class,()->vault.open(sealed,"other"));
        library.remember(profile,catalogue().byId.get("53"));
        use(new DiscordApi(this::response));library.refresh(false);await();
        assertEquals(4,hits.get());assertEquals(3,catalogue().byId.size());assertEquals("53",recent().get(0).id);
        now.addAndGet(DiscordLibrary.TTL-1);library.refresh(false);await();assertEquals(4,hits.get());
        now.incrementAndGet();first="[]";failure=403;failingServer=30;
        library.refresh(false);await();assertEquals(8,hits.get());
        assertTrue(library.state().problem);assertEquals(1,catalogue().nonempty);assertEquals(1,catalogue().byId.size());
        assertEquals("53",recent().get(0).id);
        failure=0;now.addAndGet(15*60*1000);paths.clear();last="[{\"id\":\"53\",\"name\":\"NewName\"}]";
        library.refresh(false);await();assertFalse(library.state().problem);
        assertEquals(Arrays.asList("users/@me/guilds?limit=200","guilds/30/emojis"),paths);
        assertEquals("NewName",recent().get(0).name);
        servers="invalid";library.refresh(true);await();assertEquals(1,catalogue().nonempty);
        servers="[{\"id\":\"20\",\"name\":\"Back\"}]";first=FIRST;
        library.refresh(true);await();assertEquals(1,catalogue().servers.size());assertTrue(recent().isEmpty());
        assertEquals("Back",catalogue().servers.get(0).name);assertEquals(LINK,catalogue().byId.get(TROPHY).link());
    }
    @Test public void rejectionAndRateLimitDoNotLoseSavedData()throws Exception{
        connect();now.addAndGet(DiscordLibrary.TTL);failure=429;failingServer=30;
        library.refresh(false);await();assertTrue(library.state().problem);
        assertEquals(3,catalogue().byId.size());int paused=hits.get();
        library.refresh(true);await();assertEquals(paused,hits.get());
        now.addAndGet(2499);library.refresh(false);await();assertEquals(paused,hits.get());
        failure=0;now.incrementAndGet();library.refresh(false);await();
        assertEquals(paused+2,hits.get());assertFalse(library.state().problem);
        failure=401;failingServer=0;library.refresh(true);await();assertTrue(library.state().status.contains("rejected"));
        assertEquals(3,catalogue().byId.size());int auth=hits.get();
        now.addAndGet(3*DiscordLibrary.TTL);library.refresh(false);await();assertEquals(auth,hits.get());
        failure=0;String profile=library.state().profile;library.remember(profile,catalogue().byId.get(TROPHY));
        first="[]";assertTrue(library.connect("replacement"));await();
        assertNotEquals(profile,library.state().profile);assertTrue(recent().isEmpty());assertEquals(1,catalogue().byId.size());
        library.disconnect();await();
        assertTrue(prefs.getAll().isEmpty());assertFalse(new File(app.getNoBackupFilesDir(),"discord-catalogue.bin").exists());
    }
    @Test public void interruptedForcedRefreshResumesEvenOnColdStart()throws Exception{
        connect();failure=429;failingServer=25;library.refresh(true);await();
        assertTrue(library.state().problem);assertEquals(3,catalogue().byId.size());
        use(new DiscordApi(this::response));paths.clear();failure=0;
        library.observe(()->{});library.refresh(false);await();
        assertEquals(3,catalogue().byId.size());assertTrue(paths.isEmpty());
        now.addAndGet(2700);shadowOf(Looper.getMainLooper()).idleFor(2800,TimeUnit.MILLISECONDS);await();
        assertEquals(Arrays.asList("users/@me/guilds?limit=200","guilds/25/emojis","guilds/30/emojis"),paths);
        assertFalse(library.state().problem);
    }
    @Test public void lateWorkCannotRepopulateADisconnectedAccount()throws Exception{
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        use(new DiscordApi((url,auth,max)->{
            entered.countDown();
            try{release.await(10,TimeUnit.SECONDS);}catch(InterruptedException ignored){}
            return bytes(SERVERS);
        }));
        assertTrue(library.connect(SAMPLE));assertTrue(entered.await(10,TimeUnit.SECONDS));
        assertTrue(library.state().busy);library.disconnect();release.countDown();await();
        assertFalse(library.state().connected());assertTrue(catalogue().byId.isEmpty());assertTrue(prefs.getAll().isEmpty());
        assertFalse(new File(app.getNoBackupFilesDir(),"discord-catalogue.bin").exists());
    }

    private static View find(View v,String label){
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(label.equals(v.getContentDescription()))return v;
        if(v instanceof TextView&&(label.contentEquals(((TextView)v).getText())
                ||label.equals(String.valueOf(((TextView)v).getHint()))))return v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                View found=find(group.getChildAt(i),label);if(found!=null)return found;
            }
        }
        return null;
    }
    private static View require(View root,String label){View v=find(root,label);assertNotNull(label,v);return v;}
    private void save(View v,String name)throws IOException{
        String path=System.getProperty("jora.shots");if(path==null)return;
        Bitmap bitmap=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(bitmap));
        try(FileOutputStream out=new FileOutputStream(new File(path,name+".png"))){
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{bitmap.recycle();}
    }
    private void layout(){
        board.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1600,View.MeasureSpec.AT_MOST));
        board.layout(0,0,720,board.getMeasuredHeight());
    }
    private void editor(String app,int type,int options){
        board.clearSession();
        EditorInfo info=new EditorInfo();info.packageName=app;info.inputType=type;info.imeOptions=options;
        new Field(info,cfg).show(board,cfg);board.open("emoji");layout();
    }
    private void attach(){
        window=Robolectric.buildActivity(Activity.class).setup();Activity activity=window.get();
        board=new Board(activity,cfg,new Clips(cfg,()->{}),new Board.Host(){
            public void press(String key,String value){fail("Unexpected key "+key);}
            public void glide(Glide.Trace t){fail("Unexpected glide");}
            public boolean insertDiscord(Face f){if(!accept)return false;inserted.add(f.link());return true;}
        });
        board.setEmoji(new Emoji(cfg));
        FrameLayout frame=new FrameLayout(activity);frame.addView(board,new FrameLayout.LayoutParams(-1,-2));
        activity.setContentView(frame);idle();editor(PACKAGE,InputType.TYPE_CLASS_TEXT,0);
    }
    private void click(String label){assertTrue(require(board,label).performClick());idle();layout();}
    private void tap(View v){
        int[] b=new int[2],t=new int[2];board.getLocationInWindow(b);v.getLocationInWindow(t);
        float x=t[0]-b[0]+v.getWidth()/2f,y=t[1]-b[1]+v.getHeight()/2f;
        long start=SystemClock.uptimeMillis();
        for(int action=0;action<2;action++){
            MotionEvent e=MotionEvent.obtain(start,start+action*35,action,x,y,0);
            board.dispatchTouchEvent(e);e.recycle();
        }
        idle();layout();
    }
    private ListView grid(){DiscordPanel panel=ReflectionHelpers.getField(board,"discord");return ReflectionHelpers.getField(panel,"list");}
    private void awaitImages(View v)throws Exception{
        if(v instanceof ImageView){
            Future<?> job=ReflectionHelpers.getField(v,"pending");
            if(job!=null&&!job.isCancelled())job.get(15,TimeUnit.SECONDS);
        }
        if(v instanceof ViewGroup){
            ViewGroup parent=(ViewGroup)v;
            for(int i=0;i<parent.getChildCount();i++)awaitImages(parent.getChildAt(i));
        }
    }
    private void loaded()throws Exception{idle();layout();awaitImages(grid());idle();layout();}
    private void examples()throws Exception{
        String example=System.getenv("JORA_DISCORD_SAMPLE");
        if(example!=null)sample=Files.readAllBytes(new File(example).toPath());
        String[] icons={"😂","🌈","⭐","🏆","💕","🍓","😎","🍕","🦊","😊","🤯","💙","💯","🔥","🎧","🦋","🍄","👀","🐝","🐧","🌸","🤗","🥰","😜","💫","🍩","🐳","🎉","😇","🌙"};
        pictures=new byte[icons.length][];
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setTextSize(39);paint.setTextAlign(Paint.Align.CENTER);
        for(int i=0;i<pictures.length;i++){
            Bitmap bitmap=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888);
            new Canvas(bitmap).drawText(icons[i],24,37,paint);
            ByteArrayOutputStream out=new ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.PNG,100,out);
            pictures[i]=out.toByteArray();bitmap.recycle();
        }
        first=FIRST.substring(0,FIRST.length()-1)+extra(16,1000)+"]";
        last=LAST.substring(0,LAST.length()-1)+extra(97,2000)+"]";
    }
    private String extra(int count,int base){
        StringBuilder all=new StringBuilder();
        for(int i=0;i<count;i++)all.append(",{\"id\":\"").append(base+i).append("\",\"name\":\"Joy_").append(base+i).append("\"}");
        return all.toString();
    }

    @Test @org.robolectric.annotation.Config(sdk=26)
    public void androidEightStillInsertsWebpForGifPreviews()throws Exception{
        examples();
        String path=System.getenv("JORA_DISCORD_LEGACY");
        if(path!=null)legacySample=Files.readAllBytes(new File(path).toPath());
        connect();attach();click("Discord emoji");loaded();
        ImageView tile=(ImageView)require(board,":PepeTrophy:");
        assertNotNull(tile.getDrawable());
        assertTrue(mediaPaths.contains("https://cdn.discordapp.com/emojis/"+TROPHY+".gif?size=48"));
        if(legacySample!=null){
            // Robolectric 4.15 has no native implementation of Android 8's Movie decoder.
            // Check the real GIF's bitmap fallback there and animation on capable runtimes.
            Movie movie=Movie.decodeByteArray(legacySample,0,legacySample.length);
            if(movie==null){
                assertTrue(tile.getDrawable() instanceof android.graphics.drawable.BitmapDrawable);
                Bitmap bitmap=((android.graphics.drawable.BitmapDrawable)tile.getDrawable()).getBitmap();
                assertEquals(48,bitmap.getWidth());assertEquals(48,bitmap.getHeight());
            }else{
                assertTrue(movie.duration()>0);assertTrue(tile.getDrawable() instanceof Animatable);
            }
        }
        click(":PepeTrophy:");assertEquals(Collections.singletonList(LINK),inserted);
        assertTrue(recent().get(0).animated);
    }
    @Test public void thumbnailsShareTheDownloadButNotTheDrawable()throws Exception{
        examples();connect();
        String profile=library.state().profile;Face face=catalogue().byId.get(TROPHY);
        List<android.graphics.drawable.Drawable> rendered=new ArrayList<>();
        DiscordImages images=new DiscordImages(library,profile);
        try{
            Future<?> first=images.load(face,rendered::add),second=images.load(face,rendered::add);
            first.get(10,TimeUnit.SECONDS);second.get(10,TimeUnit.SECONDS);idle();
            assertEquals(1,downloads.get());assertEquals(2,rendered.size());
            assertNotNull(rendered.get(0));assertNotNull(rendered.get(1));assertNotSame(rendered.get(0),rendered.get(1));
        }finally{images.close();}
        DiscordImages fresh=new DiscordImages(library,profile);
        try{
            fresh.load(face,rendered::add).get(10,TimeUnit.SECONDS);idle();
            assertEquals(3,rendered.size());assertNotNull(rendered.get(2));assertEquals(1,downloads.get());
        }finally{fresh.close();}
        File folder=new File(app.getCacheDir(),"discord-"+profile);assertTrue(folder.isDirectory());
        library.disconnect();await();assertFalse(folder.exists());
    }
    @Test public void recentIsUniqueBoundedAndAccountScoped()throws Exception{
        first=FIRST.substring(0,FIRST.length()-1)+extra(80,3000)+"]";connect();
        String id=library.state().profile;
        for(int n=0;n<70;n++)library.remember(id,catalogue().byId.get(Integer.toString(3000+n)));
        assertEquals(36,recent().size());assertEquals("3069",recent().get(0).id);
        library.remember(id,catalogue().byId.get("3042"));assertEquals(36,recent().size());
        assertEquals("3042",recent().get(0).id);assertEquals("3069",recent().get(1).id);
        library.remember("other",catalogue().byId.get("3000"));assertEquals("3042",recent().get(0).id);
        library.clearRecents();assertTrue(recent().isEmpty());assertEquals(83,catalogue().byId.size());
    }
    @Test public void automaticSyncStartsFromAnOrdinaryDiscordEditorOnly()throws Exception{
        connect();now.addAndGet(DiscordLibrary.TTL);
        org.robolectric.android.controller.ServiceController<JoraService> controller=Robolectric.buildService(JoraService.class).create();
        JoraService service=controller.get();service.onCreateInputView();
        try{
            EditText input=new EditText(service);
            android.view.inputmethod.BaseInputConnection connection=new android.view.inputmethod.BaseInputConnection(input,true);
            ReflectionHelpers.setField(service,"mStartedInputConnection",connection);
            ReflectionHelpers.setField(service,"mInputConnection",connection);
            ReflectionHelpers.setField(service,"mInputStarted",true);
            EditorInfo info=new EditorInfo();info.packageName="com.other";info.inputType=InputType.TYPE_CLASS_TEXT;
            ReflectionHelpers.setField(service,"mInputEditorInfo",info);
            service.onStartInput(info,false);service.onStartInputView(info,false);
            assertEquals(4,hits.get());assertFalse(library.state().busy);
            info.packageName=PACKAGE;info.inputType|=InputType.TYPE_TEXT_VARIATION_PASSWORD;
            service.onStartInput(info,false);service.onStartInputView(info,false);
            assertEquals(4,hits.get());assertFalse(library.state().busy);
            info.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;
            service.onStartInput(info,false);service.onStartInputView(info,false);await();
            assertEquals(8,hits.get());assertFalse(library.state().busy);
            service.onStartInput(info,true);service.onStartInputView(info,true);await();
            assertEquals(8,hits.get());assertEquals(0,downloads.get());
        }finally{service.onFinishInputView(true);service.onFinishInput();controller.destroy();}
    }
    @Test public void onlyInDiscordAndNoRequestsInPrivateEditors()throws Exception{
        attach();
        assertNull(find(board,"Emoticons"));require(board,"Discord emoji");
        click("Discord emoji");assertEquals("discord",board.panel());require(board,"Set up Discord");
        save(board,"discord-empty");click("Set up Discord");
        Intent opened=shadowOf((Application)app).getNextStartedActivity();
        assertEquals("discord",opened.getStringExtra("page"));
        assertEquals(0,hits.get());
        editor("org.example",InputType.TYPE_CLASS_TEXT,0);
        assertNull(find(board,"Discord emoji"));click("Emoticons");assertEquals("emoticons",board.panel());
        board.open("discord");assertEquals("emoticons",board.panel());
        editor("com.discord.fake",InputType.TYPE_CLASS_TEXT,0);assertNull(find(board,"Discord emoji"));
        connect();now.addAndGet(DiscordLibrary.TTL);int calls=hits.get();
        editor(PACKAGE,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);
        assertFalse(board.discordAllowed());click("Discord emoji");assertNull(find(board,"After Hours"));
        editor(PACKAGE,InputType.TYPE_CLASS_TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        click("Discord emoji");assertNull(find(board,"Search Discord emoji"));assertEquals(0,downloads.get());
        assertEquals(calls,hits.get());cfg.set("incognito",true);
        editor(PACKAGE,InputType.TYPE_CLASS_TEXT,0);assertFalse(board.discordAllowed());
        cfg.set("incognito",false);editor(PACKAGE,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,0);
        assertTrue(board.discordAllowed());click("Discord emoji");await();layout();
        assertEquals(calls+4,hits.get());require(board,":PepeTrophy:");
    }
    @Test public void scrollBrowseSearchTapAndRecent()throws Exception{
        examples();connect();attach();
        assertNull(find(board,"Emoticons"));click("Discord emoji");loaded();
        assertEquals(776,board.getHeight());assertTrue(require(board,"Discord emoji").isSelected());
        require(board,"After Hours");require(board,"Jump to ঢাকা ক্লাব");assertNull(find(board,"No emoji"));
        ImageView trophy=(ImageView)require(board,":PepeTrophy:");
        assertNotNull(trophy.getDrawable());
        if(sample!=null)assertTrue(trophy.getDrawable() instanceof Animatable);
        assertTrue(downloads.get()<catalogue().byId.size());
        accept=false;click(":Waves:");assertTrue(recent().isEmpty());
        accept=true;tap(require(board,":PepeTrophy:"));assertEquals(Collections.singletonList(LINK),inserted);
        assertEquals(1,recent().size());assertEquals(TROPHY,recent().get(0).id);
        click(":Waves:");click(":PepeTrophy:");loaded();
        assertEquals("https://cdn.discordapp.com/emojis/52.webp?size=48",inserted.get(1));
        assertEquals(2,recent().size());assertEquals(TROPHY,recent().get(0).id);assertEquals("52",recent().get(1).id);
        require(board,"Recently used");save(board,"discord-panel");
        click("Jump to ঢাকা ক্লাব");loaded();assertTrue(grid().getFirstVisiblePosition()>0);
        require(board,":Smile:");grid().scrollListBy(280);loaded();assertTrue(grid().getFirstVisiblePosition()>5);
        click("Discord emoji");assertEquals(0,grid().getFirstVisiblePosition());
        click("Search Discord emoji");assertEquals("discordFind",board.panel());
        board.discordBrowse(":pepetrophy:");layout();loaded();require(board,":PepeTrophy:");
        assertNull(find(board,":Waves:"));assertNull(find(board,"Jump to ঢাকা ক্লাব"));
        board.discordBrowse("<a:PepeTrophy:"+TROPHY+">");layout();require(board,":PepeTrophy:");
        board.discordBrowse("ঢাকা");layout();require(board,":Smile:");assertNull(find(board,":PepeTrophy:"));
        board.discordBrowse("no_matches");layout();click("Clear search");
        assertEquals(4,hits.get());loaded();
        click("Emoji");click("Discord emoji");loaded();assertEquals(2,recent().size());
        View stale=require(board,":PepeTrophy:");int count=inserted.size();
        library.disconnect();await();layout();stale.performClick();assertEquals(count,inserted.size());
        require(board,"Set up Discord");assertNull(find(board,":PepeTrophy:"));
    }
    @Test public void recentRowsCanGrowWhileBrowsingInBangla()throws Exception{
        examples();connect();cfg.set("height",75);cfg.set("hand",2);cfg.set("tenor",false);cfg.set("bn",true);
        attach();click("Discord emoji");loaded();require(board,"সম্প্রতি ব্যবহৃত");
        assertEquals(776,board.getHeight());assertNull(find(board,"GIFs"));
        for(int i=0;i<12;i++){click(":Joy_"+(1000+i)+":");}
        assertEquals(12,recent().size());assertEquals(12,inserted.size());
        click("Jump to ঢাকা ক্লাব");loaded();require(board,":Smile:");
        for(int i=0;i<12;i++){click(":Joy_"+(2000+i)+":");}
        require(board,":Smile:");assertEquals(24,recent().size());
        assertEquals(24,inserted.size());
        library.clearRecents();idle();layout();
        assertTrue(recent().isEmpty());require(board,":Smile:");
    }
    @Test @org.robolectric.annotation.Config(qualifiers="w752dp-h360dp-land-xhdpi")
    public void landscapeGridStaysWithinThePickerBounds()throws Exception{
        examples();connect();cfg.set("height",135);cfg.set("hand",1);
        attach();click("Discord emoji");loaded();
        assertEquals(android.content.res.Configuration.ORIENTATION_LANDSCAPE,board.getResources().getConfiguration().orientation);
        board.measure(View.MeasureSpec.makeMeasureSpec(1504,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.AT_MOST));
        board.layout(0,0,1504,board.getMeasuredHeight());
        assertEquals(490,board.getHeight());
        View tab=require(board,"Discord emoji");assertTrue(tab.isSelected());
        assertEquals(1504,board.getWidth());assertTrue(grid().getHeight()>0);
        require(board,":PepeTrophy:");
    }
    @Test public void companionUsesMaskedFieldAndDisconnects()throws Exception{
        Intent i=new Intent(app,HomeActivity.class).putExtra("page","discord");
        ActivityController<HomeActivity> screen=Robolectric.buildActivity(HomeActivity.class,i).setup();
        try{
            View root=screen.get().getWindow().getDecorView();idle();
            EditText field=(EditText)require(root,"Discord account token");
            assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD,field.getInputType()&InputType.TYPE_MASK_VARIATION);
            assertTrue((field.getImeOptions()&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0);
            assertFalse(field.isSaveEnabled());save(root,"discord-setup");
            field.setText("bad input");require(root,"Connect & sync").performClick();idle();assertEquals(0,hits.get());
            app.getSharedPreferences("clips",0).edit().putString("c1",SAMPLE).putString("c2","Keep").apply();
            app.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("fixture",SAMPLE));
            require(root,"Paste token").performClick();idle();
            assertEquals(SAMPLE,field.getText().toString());assertEquals(0,hits.get());
            require(root,"Connect & sync").performClick();await();
            assertEquals("",field.getText().toString());assertFalse(field.isShown());
            assertNull(app.getSharedPreferences("clips",0).getString("c1",null));
            assertEquals("Keep",app.getSharedPreferences("clips",0).getString("c2",null));
            require(root,"Up to date");require(root,"3 emoji · 2 servers");save(root,"discord-connected");
            require(root,"Refresh now").performClick();await();assertEquals(8,hits.get());
            require(root,"Replace token").performClick();idle();
            assertEquals("",field.getText().toString());assertTrue(field.isShown());
            require(root,"Cancel").performClick();idle();assertFalse(field.isShown());
            require(root,"Disconnect").performClick();idle();assertTrue(library.state().connected());
            require(root,"Tap again to disconnect").performClick();await();assertFalse(library.state().connected());
            assertTrue(field.isShown());assertTrue(prefs.getAll().isEmpty());
        }finally{screen.pause().stop().destroy();}
    }
}
