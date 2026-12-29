package io.jora.keyboard;

import android.content.*;
import android.os.*;
import android.util.AtomicFile;
import java.io.*;
import java.security.GeneralSecurityException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.LongSupplier;
import static io.jora.keyboard.DiscordApi.*;

/** One serial refresh shared by the settings app and the IME. Workers never receive editor text. */
final class DiscordLibrary {
    static final long TTL=12*60*60*1000L;
    private static final long RETRY=15*60*1000L;
    private static DiscordLibrary instance;
    static synchronized DiscordLibrary get(Context context){
        Context app=context.getApplicationContext();
        if(instance==null||instance.app!=app)
            instance=new DiscordLibrary(app,new DiscordApi(),new DiscordVault(),System::currentTimeMillis);
        return instance;
    }
    static final class State {
        final String profile,status;
        final DiscordCatalogue catalogue;
        final boolean busy,problem;
        State(String profile,DiscordCatalogue data,boolean busy,boolean problem,String status){
            this.profile=profile;catalogue=data;this.busy=busy;this.problem=problem;this.status=status;
        }
        boolean connected(){return !profile.isEmpty();}
    }
    final Context app;
    final DiscordApi api;
    private final DiscordVault vault;
    private final LongSupplier clock;
    private final SharedPreferences prefs;
    private final AtomicFile file;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Set<Runnable> listeners=new LinkedHashSet<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor(job->{
        Thread t=new Thread(job,"Jora-Discord");t.setPriority(Thread.NORM_PRIORITY-1);return t;
    });
    private volatile State state;
    private boolean loaded;
    private volatile int version;
    private Future<?> task;
    private final Runnable retry=()->{if(!listeners.isEmpty())refresh(false);};
    DiscordLibrary(Context app,DiscordApi api,DiscordVault vault,LongSupplier clock){
        this.app=app;this.api=api;this.vault=vault;this.clock=clock;
        prefs=app.getSharedPreferences("discord",Context.MODE_PRIVATE);
        file=new AtomicFile(new File(app.getNoBackupFilesDir(),"discord-catalogue.bin"));
        state=new State(prefs.getString("profile",""),DiscordCatalogue.EMPTY,false,false,"");
    }
    State state(){return state;}
    void observe(Runnable listener){listeners.add(listener);}
    void remove(Runnable listener){
        listeners.remove(listener);
        if(listeners.isEmpty())main.removeCallbacks(retry);
    }
    private void resumeAfter(long remaining){
        main.removeCallbacks(retry);
        if(remaining>0)main.postDelayed(retry,remaining+100);
    }
    private void notifyChanged(){
        main.post(()->{for(Runnable r:new ArrayList<>(listeners))r.run();});
    }
    private synchronized void publish(int ticket,State next){
        if(ticket!=version)return;
        state=next;notifyChanged();
    }
    private void cancel(){
        version++;main.removeCallbacks(retry);
        // Disconnection cleanup is also queued on this worker. Never cancel an erase
        // just because a different account was connected immediately afterwards.
        if(task!=null&&state.busy)task.cancel(true);
    }
    synchronized boolean connect(String input){
        String token=authorization(input);
        if(token.isEmpty())return false;
        State old=state;
        cancel();
        int ticket=version;
        String profile=UUID.randomUUID().toString();
        publish(ticket,new State("",DiscordCatalogue.EMPTY,true,false,"Saving on this device…"));
        task=worker.submit(()->{
            try{
                String sealed=vault.seal(token,profile);
                synchronized(this){
                    if(version!=ticket)return;
                    prefs.edit().clear().putString("profile",profile).putString("credential",sealed).apply();
                    loaded=true;
                    publish(ticket,new State(profile,DiscordCatalogue.EMPTY,true,false,"Finding servers…"));
                }
                file.delete();DiscordImages.erase(app,old.profile);
                update(ticket,profile,token,true,DiscordCatalogue.EMPTY);
            }catch(GeneralSecurityException|IOException|RuntimeException error){
                publish(ticket,new State(old.profile,old.catalogue,false,true,"Couldn’t save the token. Unlock the device and try again."));
            }
        });
        return true;
    }
    synchronized void disconnect(){
        cancel();
        String profile=prefs.getString("profile","");
        prefs.edit().clear().apply();loaded=false;
        publish(version,new State("",DiscordCatalogue.EMPTY,false,false,"Disconnected"));
        task=worker.submit(()->{
            file.delete();DiscordImages.erase(app,profile);
            try{vault.erase();}catch(GeneralSecurityException|IOException|RuntimeException ignored){}
        });
    }
    synchronized void refresh(boolean manual){
        State current=state;
        if(!current.connected()||current.busy)return;
        long now=clock.getAsLong();
        if(loaded&&!due(now,manual)){
            resumeAfter(prefs.getLong("until",0)-now);
            if(manual)publish(version,new State(current.profile,current.catalogue,false,true,
                    "Discord asked us to wait. Retry in "+Math.max(1,(prefs.getLong("until",0)-now+999)/1000)+" s."));
            return;
        }
        int ticket=++version;
        main.removeCallbacks(retry);
        publish(ticket,new State(current.profile,current.catalogue,true,false,"Checking servers…"));
        task=worker.submit(()->{
            String profile=current.profile;
            DiscordCatalogue known=loaded?current.catalogue:DiscordCatalogue.load(file,profile);
            synchronized(this){
                if(version!=ticket)return;
                loaded=true;
                if(!due(clock.getAsLong(),manual)&&(known!=DiscordCatalogue.EMPTY||prefs.getLong("until",0)>now||prefs.getBoolean("failed",false))){
                    resumeAfter(prefs.getLong("until",0)-clock.getAsLong());
                    publish(ticket,new State(profile,known,false,prefs.getBoolean("failed",false),prefs.getString("status","")));
                    return;
                }
                publish(ticket,new State(profile,known,true,false,"Checking servers…"));
            }
            String token;
            try{token=vault.open(prefs.getString("credential",""),profile);}
            catch(GeneralSecurityException|IOException|RuntimeException error){
                finish(ticket,profile,known,true,"Unlock this device or replace the token.",RETRY,0);return;
            }
            update(ticket,profile,token,manual,known);
        });
    }
    private boolean due(long now,boolean manual){
        if(now<prefs.getLong("checked",0))return true;
        if(prefs.getLong("until",0)>now)return false;
        return manual||now>=prefs.getLong("next",0);
    }
    private boolean obsolete(int ticket){
        return ticket!=version||Thread.currentThread().isInterrupted();
    }
    // If a forced pass is paused, the next automatic pass should resume at the
    // first unfinished server, even if those old results are less than 12 hours old.
    private static void staleFrom(List<Guild> servers,int start){
        for(int i=start;i<servers.size();i++){
            Guild g=servers.get(i);
            servers.set(i,new Guild(g.id,g.name,0,g.faces));
        }
    }
    private void update(int ticket,String profile,String token,boolean force,DiscordCatalogue previous){
        if(obsolete(ticket))return;
        DiscordCatalogue latest=previous;
        try{
            List<Guild> servers=api.guilds(token);
            if(obsolete(ticket))return;
            Map<String,Guild> old=new HashMap<>();
            for(Guild g:previous.servers)old.put(g.id,g);
            // A complete membership list is authoritative. Keep old emoji for current
            // memberships until each server supplies its own successful response.
            ArrayList<Guild> merged=new ArrayList<>(servers.size());
            for(Guild server:servers){
                Guild prior=old.get(server.id);
                merged.add(prior==null?server:new Guild(server.id,server.name,prior.fetched,prior.faces));
            }
            int failed=0,networkErrors=0;
            long progressAt=0;
            for(int i=0;i<merged.size();i++){
                if(obsolete(ticket))return;
                Guild g=merged.get(i);
                long now=clock.getAsLong();
                if(!force&&g.fetched>0&&now>=g.fetched&&now-g.fetched<TTL)continue;
                try{
                    List<Face> faces=api.emojis(token,g.id);
                    merged.set(i,new Guild(g.id,g.name,clock.getAsLong(),faces));networkErrors=0;
                }catch(Failure http){
                    if(http.status==401||http.status==429){
                        if(force)staleFrom(merged,i);
                        latest=new DiscordCatalogue(merged);
                        throw http;
                    }
                    // A 403/404 for one server must not halt all the other servers.
                    failed++;merged.set(i,new Guild(g.id,g.name,0,g.faces));
                }catch(IOException unavailable){
                    if(obsolete(ticket))return;
                    failed++;merged.set(i,new Guild(g.id,g.name,0,g.faces));
                    if(++networkErrors>=3){
                        if(force)staleFrom(merged,i+1);
                        failed+=merged.size()-i-1;break;
                    }
                }
                if(obsolete(ticket))return;
                if(now>=progressAt&&i+1<merged.size()){
                    progressAt=now+1000;
                    // When no previous data exists, make the first results usable early.
                    if(previous.byId.isEmpty())latest=new DiscordCatalogue(merged);
                    publish(ticket,new State(profile,latest,true,false,"Updating "+(i+1)+" of "+merged.size()+" servers…"));
                }
            }
            if(obsolete(ticket))return;
            latest=new DiscordCatalogue(merged);
            if(failed==0)finish(ticket,profile,latest,false,"Up to date",TTL,0);
            else finish(ticket,profile,latest,true,failed+(failed==1?" server":" servers")+" couldn’t refresh. Kept any saved emoji.",RETRY,0);
        }catch(Failure http){
            if(http.status==401)finish(ticket,profile,latest,true,"Discord rejected the token. Replace it in Jora.",Long.MAX_VALUE,0);
            else if(http.status==429)finish(ticket,profile,latest,true,"Discord paused the refresh. Retrying when allowed.",http.delay,http.delay);
            else if(http.status==403)finish(ticket,profile,latest,true,"Discord declined access to the server list.",RETRY,0);
            else finish(ticket,profile,latest,true,"Discord is unavailable. Try again later.",RETRY,0);
        }catch(IOException|RuntimeException unavailable){
            finish(ticket,profile,latest,true,"Couldn’t refresh. Check the connection and retry.",RETRY,0);
        }
    }
    private void finish(int ticket,String profile,DiscordCatalogue data,boolean problem,String message,long delay,long cooldown){
        if(obsolete(ticket))return;
        try{data.save(file,profile);}
        catch(IOException|RuntimeException error){
            problem=true;message="Couldn’t save the catalogue on this device.";delay=RETRY;
        }
        synchronized(this){
            if(obsolete(ticket))return;
            long now=clock.getAsLong();
            prefs.edit().putLong("checked",now).putLong("next",delay==Long.MAX_VALUE?delay:now+delay)
                    .putLong("until",cooldown==0?0:now+cooldown).putBoolean("failed",problem).putString("status",message).apply();
            publish(ticket,new State(profile,data,false,problem,message));
            resumeAfter(cooldown);
        }
    }
    List<Face> recent(State current){
        return current.profile.equals(state.profile)?current.catalogue.recent(prefs.getString("recent","")):Collections.emptyList();
    }
    synchronized void remember(String profile,Face face){
        if(!state.connected()||!state.profile.equals(profile)||!state.catalogue.byId.containsKey(face.id))return;
        LinkedHashSet<String> ids=new LinkedHashSet<>();ids.add(face.id);
        for(Face f:recent(state))if(ids.size()<36)ids.add(f.id);
        prefs.edit().putString("recent",String.join(",",ids)).apply();
    }
    void clearRecents(){prefs.edit().remove("recent").apply();notifyChanged();}
}
