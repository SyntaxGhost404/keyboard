package io.jora.keyboard;

import android.content.*;
import android.util.Base64;
import java.io.*;
import java.util.*;

/** Store only deliberately inserted or starred Tenor cards. There is no search or message log. */
final class TenorHistory {
    private final SharedPreferences prefs;
    TenorHistory(Context ctx){prefs=ctx.getSharedPreferences("tenor_media",0);}
    private String key(boolean sticker,boolean favourite){
        return (sticker?"stickers/":"gifs/")+(favourite?"stars":"recent");
    }
    List<TenorPage.Result> list(boolean sticker,boolean favourite){
        ArrayList<TenorPage.Result> results=new ArrayList<>();
        String data=prefs.getString(key(sticker,favourite),"");
        if(data.isEmpty())return results;
        try(DataInputStream input=new DataInputStream(new ByteArrayInputStream(Base64.decode(data,Base64.NO_WRAP)))){
            int size=input.readUnsignedByte();
            for(int i=0;i<size;i++){
                TenorPage.Result item=TenorPage.Result.read(input);
                if(item.sticker==sticker)results.add(item);
            }
        }catch(IOException|IllegalArgumentException bad){results.clear();}
        return results;
    }
    boolean starred(TenorPage.Result item){
        for(TenorPage.Result other:list(item.sticker,true))if(other.id.equals(item.id))return true;
        return false;
    }
    void change(TenorPage.Result item,boolean favourite,boolean add){
        if(!item.valid())return;
        List<TenorPage.Result> cards=list(item.sticker,favourite);
        cards.removeIf(card->item.id.equals(card.id));
        if(add)cards.add(0,item);
        int count=Math.min(favourite?100:36,cards.size());
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(bytes)){
            out.writeByte(count);
            for(int i=0;i<count;i++)cards.get(i).write(out);
        }catch(IOException invalid){return;}
        prefs.edit().putString(key(item.sticker,favourite),Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP)).apply();
    }
    void clear(){prefs.edit().clear().apply();}
}
