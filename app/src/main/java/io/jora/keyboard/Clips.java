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
    String read(boolean explicit){
        if(clipboard==null)return "";
        try{
            ClipData clip=clipboard.getPrimaryClip();
            if(clip==null||clip.getItemCount()==0)return "";
            PersistableBundle extras=clip.getDescription().getExtras();
            if(!explicit&&extras!=null&&extras.getBoolean("android.content.extra.IS_SENSITIVE",false))return "";
            CharSequence text=clip.getItemAt(0).getText();
            if(text==null||text.length()>1000000)return "";
            return text.toString();
        }catch(RuntimeException e){return "";}
    }
    private void capture(){
        if(!options.yes("history"))return;
        String text=read(false);
        if(text.trim().isEmpty()||text.length()>4000||text.matches("\\s*[0-9০-৯ -]{3,22}\\s*"))return;
        for(Entry e:recent())if(e.text.equals(text))return;
        store.edit().putString("c"+System.currentTimeMillis(),text).apply();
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
    void pin(String id){
        String s=store.getString(id,null);
        if(s==null)return;
        store.edit().remove(id).putString((id.startsWith("p")?"c":"p")+System.currentTimeMillis(),s).apply();
    }
    void remove(String id){store.edit().remove(id).apply();}
    void clear(){store.edit().clear().apply();}
    String value(String id){return store.getString(id,"");}
}
