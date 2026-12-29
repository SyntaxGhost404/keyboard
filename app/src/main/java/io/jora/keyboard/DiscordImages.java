package io.jora.keyboard;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.util.LruCache;
import java.io.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.*;
import static io.jora.keyboard.DiscordApi.Face;

/** Only visible tiles request media. Credentials never go to the CDN. */
final class DiscordImages {
    private static final int LIMIT=24*1024*1024;
    private static final long AGE=7L*24*60*60*1000;
    private static final Object disk=new Object();
    private final ExecutorService workers=Executors.newFixedThreadPool(3,job->{
        Thread t=new Thread(job,"Jora-Discord-image");t.setPriority(Thread.NORM_PRIORITY-1);return t;
    });
    private final LruCache<String,byte[]> memory=new LruCache<String,byte[]>(3*1024*1024){
        @Override protected int sizeOf(String name,byte[] bytes){return bytes.length;}
    };
    private final Handler main=new Handler(Looper.getMainLooper());
    private final DiscordLibrary library;
    private final String profile;
    private final File dir;
    private volatile boolean closed;
    private volatile long retryAt;
    private int writes;
    interface Result {void ready(Drawable d);}
    DiscordImages(DiscordLibrary library,String profile){
        this.library=library;this.profile=profile;dir=directory(library.app,profile);
    }
    private static File directory(Context app,String profile){
        return new File(app.getCacheDir(),"discord-"+profile);
    }
    static void erase(Context app,String profile){
        if(profile.isEmpty())return;
        synchronized(disk){
            File dir=directory(app,profile);
            File[] files=dir.listFiles();
            if(files!=null)for(File file:files)file.delete();
            dir.delete();
        }
    }
    private boolean active(){return !closed&&profile.equals(library.state().profile);}
    private void trim(){
        File[] files=dir.listFiles();
        if(files==null)return;
        Arrays.sort(files,Comparator.comparingLong(File::lastModified));
        long total=0;
        for(File f:files)total+=f.length();
        long expired=System.currentTimeMillis()-AGE;
        for(File f:files){
            if(total<=LIMIT&&f.lastModified()>=expired)break;
            long size=f.length();if(f.delete())total-=size;
        }
    }
    private boolean cancelled(){return !active()||Thread.currentThread().isInterrupted();}
    private Drawable thumbnail(Face face)throws IOException{
        // A recent item and its server tile share a catalogue entry. Coalesce identical
        // requests while giving each tile an independent animation and drawable callback.
        synchronized(face){
            if(cancelled())return null;
            String key=face.id+(face.animated?".animated":".still");
            File cache=new File(dir,key);
            byte[] bytes=memory.get(key);
            if(bytes==null&&cache.length()>0&&cache.length()<=1024*1024){
                try{bytes=Files.readAllBytes(cache.toPath());}catch(IOException ignored){}
            }
            boolean downloaded=bytes==null;
            if(downloaded){
                if(SystemClock.elapsedRealtime()<retryAt)return null;
                try{bytes=library.api.image(face,Build.VERSION.SDK_INT<28);}
                catch(DiscordApi.Failure limit){
                    if(limit.status==429)retryAt=SystemClock.elapsedRealtime()+limit.delay;
                    return null;
                }
            }
            if(cancelled())return null;
            Drawable image;
            try{image=TenorImages.preview(library.app,bytes,96);}
            catch(IOException|RuntimeException badImage){
                if(!cancelled()){cache.delete();memory.remove(key);}
                return null;
            }
            if(cancelled())return null;
            memory.put(key,bytes);
            if(downloaded)synchronized(disk){
                if(!cancelled()&&(dir.exists()||dir.mkdirs())){
                    try{
                        Files.write(cache.toPath(),bytes);
                        if(writes++%32==0)trim();
                    }catch(IOException ignored){cache.delete();}
                }
            }
            return image;
        }
    }
    Future<?> load(Face face,Result result){
        if(!active())return null;
        return workers.submit(()->{
            Drawable image=null;
            try{image=thumbnail(face);}catch(IOException|RuntimeException unavailable){}
            if(cancelled())return;
            Drawable drawable=image;
            main.post(()->{if(active())result.ready(drawable);});
        });
    }
    void close(){
        closed=true;workers.shutdownNow();main.removeCallbacksAndMessages(null);memory.evictAll();
    }
}
