package io.jora.keyboard;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.provider.Settings;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import java.util.*;

final class Config {
    final Context app;
    final SharedPreferences prefs;
    static final String[] THEMES={"System","Cloud","Graphite","Parchment","Ocean","AMOLED"};
    static final String[] HAND={"Full width","Left","Right","Split"};
    static final String[] MODE={"Normal","Suggest only","Private"};
    static final Set<String> ON=new HashSet<>(Arrays.asList(
            "strip","words","next","auto","caps","undo","period","spell","grammar","checkNeural",
            "correctionHints","gesture","trail","cursor","scrub","vibrate","preview","borders","emoji","emojiKey",
            "dependents","smartSpace","normalise","autoSymbols","languageKey","longSymbols","replies"));
    Config(Context c){
        app=c.getApplicationContext();
        prefs=app.getSharedPreferences("options",0);
    }
    boolean yes(String key){return prefs.getBoolean(key,ON.contains(key));}
    void set(String name,boolean value){prefs.edit().putBoolean(name,value).apply();}
    int number(String key,int def){return prefs.getInt(key,def);}
    void set(String name,int value){prefs.edit().putInt(name,value).apply();}
    String get(String name,String def){return prefs.getString(name,def);}
    void set(String name,String s){prefs.edit().putString(name,s).apply();}
    boolean bn(){return yes("bn");}
    boolean dark(){
        int theme=number("theme",0);
        return theme==2||theme==5 || (theme==0&&(app.getResources().getConfiguration().uiMode&
                Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
    }
    boolean granted(String perm){return app.checkSelfPermission(perm)==PackageManager.PERMISSION_GRANTED;}
    boolean contacts(){return yes("contacts")&&granted(Manifest.permission.READ_CONTACTS);}
    boolean enabled(){
        InputMethodManager im=app.getSystemService(InputMethodManager.class);
        for(InputMethodInfo info:im.getEnabledInputMethodList())if(app.getPackageName().equals(info.getPackageName()))return true;
        return false;
    }
    boolean active(){
        String name=Settings.Secure.getString(app.getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
        return name!=null&&name.startsWith(app.getPackageName()+"/");
    }
    static void launch(Context c,String destination){
        Intent i=new Intent(c,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("page",destination);c.startActivity(i);
    }
}
