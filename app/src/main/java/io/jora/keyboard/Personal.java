package io.jora.keyboard;

import android.content.*;
import android.database.*;
import android.provider.ContactsContract;
import android.os.*;
import java.util.*;

/** Explicit dictionary, exceptions, local frequency counts, and revocable in-memory contacts. */
final class Personal {
    final SharedPreferences dictionary,learned,exceptions;
    private final Config config;
    private volatile List<String> names=Collections.emptyList();
    private volatile int revision=0, loaded=-1;
    private ContentObserver observer;
    private static final String LINK=" • ";
    Personal(Config c) {
        config=c;
        dictionary=c.app.getSharedPreferences("user_words",0);
        learned=c.app.getSharedPreferences("learned",0);
        exceptions=c.app.getSharedPreferences("exceptions",0);
    }
    void save(String term,String alias) {
        term=term.trim();alias=alias.trim();
        if(!term.isEmpty()&&term.length()<=96&&alias.length()<=96)
            dictionary.edit().putString(term,alias).apply();
    }
    void remove(String word){dictionary.edit().remove(word).apply();}
    void forbid(String before,String after){exceptions.edit().putBoolean(Writing.key(before)+LINK+Writing.key(after),true).apply();}
    boolean forbidden(String before,String after){
        return after!=null&&exceptions.contains(Writing.key(before)+LINK+Writing.key(after));
    }
    void forget(String word) {
        String key=Writing.key(word);
        SharedPreferences.Editor e=learned.edit();
        for(String k:learned.getAll().keySet())if(k.endsWith("/"+key)||k.contains("/"+key+"/"))e.remove(k);
        e.apply();
        exceptions.edit().putBoolean("hide/"+key,true).apply();
    }
    boolean hidden(String word){return exceptions.contains("hide/"+Writing.key(word));}
    boolean protects(String word){
        String key=Writing.key(word);
        if(dictionary.contains(word)||dictionary.contains(key))return true;
        for(Map.Entry<String,?> e:dictionary.getAll().entrySet()){
            if(Writing.key(e.getKey()).equals(key))return true;
            String alt=e.getValue().toString();
            if(Writing.key(alt).equals(key)&&Writing.bangla(alt)!=Writing.bangla(e.getKey()))return true;
        }
        if(config.yes("learn")&&learned.getInt("w/"+key,0)>=2)return true;
        if(config.contacts() && loaded==revision)
            for(String name:names)if(name.equalsIgnoreCase(word))return true;
        return false;
    }
    void learn(String previous,String accepted){
        if(!config.yes("learn")||!Writing.simpleWord(accepted)||accepted.length()<2||accepted.length()>26)return;
        String word=Writing.key(accepted);
        String w="w/"+word;
        SharedPreferences.Editor change=learned.edit();
        if(learned.getAll().size()>1200){
            ArrayList<Map.Entry<String,?>> old=new ArrayList<>(learned.getAll().entrySet());
            old.sort(Comparator.comparingInt(e->(Integer)e.getValue()));
            for(int i=0;i<150;i++)change.remove(old.get(i).getKey());
        }
        change.putInt(w,Math.min(500,learned.getInt(w,0)+1));
        if(Writing.simpleWord(previous)&&previous.length()<26){
            String pair="p/"+Writing.key(previous)+"/"+word;
            change.putInt(pair,Math.min(500,learned.getInt(pair,0)+1));
        }
        change.apply();
    }
    void invalidateContacts(){names=Collections.emptyList();revision++;}
    void observe(){
        if(!config.contacts()||observer!=null)return;
        observer=new ContentObserver(new Handler(Looper.getMainLooper())){
            @Override public void onChange(boolean self){invalidateContacts();}
        };
        try{config.app.getContentResolver().registerContentObserver(ContactsContract.Contacts.CONTENT_URI,true,observer);}
        catch(SecurityException ex){observer=null;invalidateContacts();}
    }
    void close(){
        if(observer!=null){
            config.app.getContentResolver().unregisterContentObserver(observer);observer=null;
        }
        invalidateContacts();
    }
    void refreshContacts(){
        if(!config.contacts()){invalidateContacts();return;}
        int myRevision=revision;
        if(loaded==myRevision)return;
        LinkedHashSet<String> list=new LinkedHashSet<>();
        String col=ContactsContract.Contacts.DISPLAY_NAME_PRIMARY;
        try(Cursor cur=config.app.getContentResolver().query(ContactsContract.Contacts.CONTENT_URI,
                new String[]{col},null,null,ContactsContract.Contacts.STARRED+" DESC, "+col+" ASC")){
            if(cur!=null)while(cur.moveToNext()&&list.size()<6000){
                String name=cur.getString(0);
                if(name==null||name.contains("@")||name.length()>58)continue;
                for(String s:Writing.split(name))if(Writing.simpleWord(s)&&s.length()>1)list.add(s);
                if(name.indexOf(' ')>0&&!name.matches(".*\\d.*"))list.add(name.trim());
            }
        }catch(RuntimeException unavailable){invalidateContacts();return;}
        if(revision==myRevision&&config.contacts()){names=new ArrayList<>(list);loaded=myRevision;}
    }
    List<String> hints(String prefix,String previous,boolean bn){
        String key=Writing.key(prefix);
        LinkedHashSet<String> result=new LinkedHashSet<>();
        if(!key.isEmpty()){
            for(Map.Entry<String,?> entry:dictionary.getAll().entrySet()){
                String s=entry.getKey(),alt=entry.getValue().toString();
                String a=Writing.key(alt);
                if(!a.isEmpty()&&a.equals(key))result.add(s);
                if(Writing.key(s).startsWith(key))result.add(s);
                if(!alt.isEmpty()&&Writing.bangla(s)!=Writing.bangla(alt)){
                    if(a.startsWith(key))result.add(alt);
                    if(Writing.key(s).equals(key))result.add(alt);
                }
            }
        }
        if(config.yes("learn")){
            String header=key.isEmpty()?"p/"+Writing.key(previous)+"/":"w/";
            List<Map.Entry<String,?>> hits=new ArrayList<>();
            for(Map.Entry<String,?> row:learned.getAll().entrySet())
                if(row.getKey().startsWith(header+key)&&(int)row.getValue()>=2)hits.add(row);
            hits.sort((a,b)->Integer.compare((Integer)b.getValue(),(Integer)a.getValue()));
            for(Map.Entry<String,?> hit:hits) {
                String target=hit.getKey().substring(header.length());
                if(result.size()<6&&Writing.bangla(target)==bn)result.add(target);
            }
        }
        if(key.length()>=2&&config.contacts()&&loaded==revision){
            int n=0;
            for(String s:names)if(s.regionMatches(true,0,prefix,0,prefix.length())){
                result.add(s);if(++n==3)break;
            }
        }
        result.removeIf(this::hidden);
        return new ArrayList<>(result);
    }
}
