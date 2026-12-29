package io.jora.keyboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.SparseArray;

/** IME-only icon set. Keep the companion's line drawings independent of the keyboard. */
final class KeyArt {
    private final Context context;
    private final SparseArray<Drawable> cache=new SparseArray<>();
    private final Ink fallback=new Ink();

    KeyArt(Context context){this.context=context;}

    private static int resource(String icon){
        switch(icon){
            case "tools":return R.drawable.ime_tools;
            case "globe":return R.drawable.ime_globe;
            case "translate":return R.drawable.ime_translate;
            case "settings":return R.drawable.ime_settings;
            case "clip":return R.drawable.ime_clip;
            case "mic":return R.drawable.ime_mic;
            case "del":return R.drawable.ime_del;
            case "smile":return R.drawable.ime_smile;
            case "enter":return R.drawable.ime_enter;
            case "pin":return R.drawable.ime_pin;
            case "trash":return R.drawable.ime_trash;
            case "paste":return R.drawable.ime_paste;
            case "edit":return R.drawable.ime_edit;
            case "back":return R.drawable.ime_back;
            case "check":return R.drawable.ime_check;
            case "plus":return R.drawable.ime_plus;
            case "undo":return R.drawable.ime_undo;
            case "redo":return R.drawable.ime_redo;
            case "search":return R.drawable.ime_search;
            case "close":return R.drawable.ime_close;
            case "next":return R.drawable.ime_next;
            case "keyboard":return R.drawable.ime_keyboard;
            case "private":return R.drawable.ime_private_mode;
            case "copy":return R.drawable.ime_copy;
            case "cut":return R.drawable.ime_cut;
            case "theme":return R.drawable.ime_theme;
            case "clock":return R.drawable.ime_clock;
            case "expand":return R.drawable.ime_expand;
            case "gif":return R.drawable.ime_gif;
            case "stickers":return R.drawable.ime_stickers;
            case "favourite":return R.drawable.ime_favourite;
            case "saved":return R.drawable.ime_saved;
            case "category0":return R.drawable.ime_category_0;
            case "category1":return R.drawable.ime_category_1;
            case "category2":return R.drawable.ime_category_2;
            case "category3":return R.drawable.ime_category_3;
            case "category4":return R.drawable.ime_category_4;
            case "category5":return R.drawable.ime_category_5;
            case "category6":return R.drawable.ime_category_6;
            case "category7":return R.drawable.ime_category_7;
            case "category8":return R.drawable.ime_category_8;
            case "category9":return R.drawable.ime_category_9;
            case "discord":return R.drawable.ime_discord;
            case "emoticons":return R.drawable.ime_emoticons;
            default:return 0;
        }
    }
    void draw(Canvas canvas,String icon,float x,float y,float size,int tint){
        int id=resource(icon);
        if(id==0){
            fallback.draw(canvas,icon,x,y,size,tint);return;
        }
        Drawable vector=cache.get(id);
        if(vector==null){
            vector=context.getDrawable(id).mutate();
            cache.put(id,vector);
        }
        int length=Math.round(size),left=Math.round(x-size/2),top=Math.round(y-size/2);
        vector.setTint(tint);
        vector.setBounds(left,top,left+length,top+length);
        vector.draw(canvas);
    }
}
