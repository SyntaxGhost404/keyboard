package io.jora.keyboard;

import android.content.*;
import android.os.PersistableBundle;
import java.util.*;

/** Clipboard history is local, opt-in, plain text only and active only with a visible IME. */
final class Clips {
    private final ClipboardManager clipboard;
    private final SharedPreferences store;
    private final Config options;
    private final ClipboardManager.OnPrimaryClipChangedListener listener;
    private boolean listening;
    static final long LIFETIME=3600000L;
    static final int MAX_SAVED=4000;
    private String available(String prefix,long now,Set<String> used){
        // Bulk operations can create several IDs in the same millisecond.
        while(!used.add(prefix+now))now--;
        return prefix+now;
    }
    private long timestamp(){
        try{
            ClipDescription description=clipboard.getPrimaryClipDescription();
            return description==null?0:description.getTimestamp();
        }catch(RuntimeException ignored){return 0;}
    }
    static final class Entry {
        final String key,text;
        final boolean pinned;
        final long when;
        Entry(String id,String value){
            key=id;text=value;pinned=id.startsWith("p");
            when=Long.parseLong(id.substring(1));
        }
    }
    Clips(Config c,Runnable refresh) {
        options=c;clipboard=c.app.getSystemService(ClipboardManager.class);
        store=c.app.getSharedPreferences("clips",0);
        listener=()->{if(listening){capture();refresh.run();}};
    }
    void start(boolean allow){
        stop();
        if(allow&&options.yes("history")&&clipboard!=null){
            clipboard.addPrimaryClipChangedListener(listener);listening=true;capture();
        }
    }
    void stop(){
        if(listening)clipboard.removePrimaryClipChangedListener(listener);
        listening=false;
    }
    // Exclude a deliberately submitted private field value from automatic suggestions
    // and history. Leave Android's clipboard and all explicitly pinned entries alone.
    void excludePrivateValue(String input){
        String value=input.trim();
        if(value.isEmpty())return;
        SharedPreferences.Editor edit=store.edit();
        for(Map.Entry<String,?> entry:store.getAll().entrySet())
            if(entry.getKey().startsWith("c")&&value.equals(entry.getValue().toString().trim()))edit.remove(entry.getKey());
        edit.apply();
    }
    // Called only by a deliberate paste into the password field. Saving typed
    // credentials must never inspect unrelated clipboard contents.
    void excludePaste(){
        long copied=timestamp();
        if(copied>0)options.prefs.edit().putLong("privateClipStamp",copied).putLong("clipSeen",copied).apply();
    }
    String read(boolean explicit){
        if(clipboard==null)return "";
        try{
            ClipData clip=clipboard.getPrimaryClip();
            if(clip==null||clip.getItemCount()==0)return "";
            PersistableBundle extras=clip.getDescription().getExtras();
            if(!explicit&&extras!=null&&extras.getBoolean("android.content.extra.IS_SENSITIVE",false))return "";
            long stamp=clip.getDescription().getTimestamp();
            if(!explicit&&stamp>0&&stamp==options.prefs.getLong("privateClipStamp",0))return "";
            CharSequence text=clip.getItemAt(0).getText();
            if(text==null||text.length()>1000000)return "";
            return text.toString();
        }catch(RuntimeException e){return "";}
    }
    private void capture(){
        if(!options.yes("history"))return;
        long copied=timestamp(),now=System.currentTimeMillis();
        if(copied>0){
            if(now-copied>=LIFETIME||options.prefs.getLong("clipSeen",0)==copied)return;
            options.prefs.edit().putLong("clipSeen",copied).apply();
        }
        String text=read(false);
        if(text.trim().isEmpty()||text.length()>MAX_SAVED||text.matches("\\s*[0-9০-৯ -]{3,22}\\s*"))return;
        SharedPreferences.Editor edit=store.edit();
        for(Entry e:recent())if(e.text.equals(text)){
            if(e.pinned)return;
            edit.remove(e.key);
        }
        long date=copied>0?Math.min(copied,now):now;
        String id=available("c",date,new HashSet<>(store.getAll().keySet()));
        edit.putString(id,text).apply();
        recent();
    }
    List<Entry> recent(){
        ArrayList<Entry> list=new ArrayList<>();
        long now=System.currentTimeMillis();
        for(Map.Entry<String,?> row:store.getAll().entrySet()){
            try{
                Entry e=new Entry(row.getKey(),row.getValue().toString());
                if(e.pinned||now>=e.when&&now-e.when<LIFETIME)list.add(e);else remove(e.key);
            }catch(RuntimeException ignored){remove(row.getKey());}
        }
        list.sort((a,b)->a.pinned!=b.pinned?(a.pinned?-1:1):Long.compare(b.when,a.when));
        int keep=0;
        Iterator<Entry> it=list.iterator();
        while(it.hasNext()){
            Entry e=it.next();
            if(!e.pinned&&++keep>18){remove(e.key);it.remove();}
        }
        return list;
    }
    void save(String text){
        if(text.trim().isEmpty()||text.length()>MAX_SAVED)return;
        SharedPreferences.Editor edit=store.edit();
        for(Entry e:recent())if(e.text.equals(text))edit.remove(e.key);
        String id=available("p",System.currentTimeMillis(),new HashSet<>(store.getAll().keySet()));
        edit.putString(id,text).apply();
    }
    void setPinned(Collection<String> ids,boolean pin){
        Set<String> all=new HashSet<>(store.getAll().keySet());
        SharedPreferences.Editor edit=store.edit();
        long now=System.currentTimeMillis();
        for(String id:ids){
            String text=store.getString(id,null);
            if(text==null||pin==id.startsWith("p"))continue;
            edit.remove(id).putString(available(pin?"p":"c",now,all),text);
        }
        edit.apply();
    }
    void removeAll(Collection<String> ids){
        SharedPreferences.Editor edit=store.edit();
        for(String id:ids)edit.remove(id);
        edit.apply();
    }
    void remove(String id){store.edit().remove(id).apply();}
    void clear(){store.edit().clear().apply();}
    String value(String id){return store.getString(id,"");}
}
