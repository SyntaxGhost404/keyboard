package io.jora.keyboard;

import android.content.*;
import android.graphics.Paint;
import java.io.*;
import java.util.*;

final class Emoji {
    static final String[] LABEL={"Recently used","Smileys and emotions","People","Animals and nature",
            "Food and drink","Travel and places","Activities and events","Objects","Symbols","Flags"};
    static final String[] START="😂 ❤️ 😍 😭 🤣 🥰 😊 🤔 😁 😘 👍 😅 🙏 😎 🔥 💕 👀 🌹 🤗 👏 🥳 🙃 ✅ 💯 💜 🇧🇩 🇬🇧".split(" ");
    private static final Map<String,String> common=new HashMap<>();
    static {
        for(String s:new String[]{
                "❤️ love heart ভালোবাসি ভালোবাসা ভালবাসা ভালবাসি হৃদয় লাভ",
                "😂 lol haha lmao হাসি হাহা মজা","😍 beautiful সুন্দর দারুণ","😢 sad কষ্ট দুঃখ",
                "👋 hello hi hey হাই হ্যালো বাই bye","👍 yes ok right great ঠিক আচ্ছা",
                "🙏 please thanks thank ধন্যবাদ প্লিজ","🎂 birthday জন্মদিন cake কেক",
                "☀️ sun morning সকাল সূর্য","🌙 night moon রাত চাঁদ","☕ coffee tea চা কফি",
                "🎉 congrats congratulations party অভিনন্দন","😴 sleep tired ঘুম",
                "🇧🇩 bangladesh বাংলাদেশ","🇬🇧 britain uk british england লন্ডন",
                "🍕 pizza পিৎজা","🔥 fire আগুন","💐 flowers ফুল","🌧️ rain বৃষ্টি",
                "😡 angry রাগ","😊 happy খুশি","😅 oops","😘 kiss চুমু","🤔 think ভাবছি"})
        {
            String[] a=s.split(" ");
            for(int i=1;i<a.length;i++)common.put(Writing.key(a[i]),a[0]);
        }
    }
    static String forWord(String word){return common.get(Writing.key(word));}
    static final class Entry {
        final String glyph,tags,description;
        final String[] tones;
        Entry(String symbol,String labels,String[] variants){
            glyph=symbol;tags=Writing.key(labels);
            int end=labels.indexOf('|');
            description=end>=0?labels.substring(0,end):labels;
            tones=variants;
        }
    }
    private final Map<String,Entry> index=new HashMap<>();
    private final ArrayList<List<Entry>> groups=new ArrayList<>();
    private final ArrayList<Entry> all=new ArrayList<>();
    private final Config options;
    final List<String> textCategories=new ArrayList<>();
    private final List<List<Entry>> textGroups=new ArrayList<>();
    private final Map<String,Entry> textIndex=new HashMap<>();
    Emoji(Config cfg) {
        options=cfg;loadEmoticons();
        for(int i=0;i<LABEL.length;i++)groups.add(new ArrayList<>());
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setTextSize(28);
        try(BufferedReader r=new BufferedReader(new InputStreamReader(cfg.app.getAssets().open("emoji.tsv"),"UTF-8"))){
            String line;
            while((line=r.readLine())!=null){
                String[] item=line.split("\t",-1);
                if(item.length!=4||!p.hasGlyph(item[1]))continue;
                Entry e=new Entry(item[1],item[2],Writing.split(item[3]));
                groups.get(1+Integer.parseInt(item[0])).add(e);
                all.add(e);index.put(e.glyph,e);
                for(String v:e.tones)index.put(v,e);
            }
        }catch(IOException ex){android.util.Log.w("Jora","Emoji data unavailable",ex);}
    }
    private void loadEmoticons(){
        textCategories.add("Recently used");textGroups.add(Collections.emptyList());
        try(BufferedReader r=new BufferedReader(new InputStreamReader(options.app.getAssets().open("emoticons.tsv"),"UTF-8"))){
            String line;
            while((line=r.readLine())!=null){
                String[] cols=line.split("\t",-1);
                if(cols.length<2)continue;
                List<Entry> group=new ArrayList<>();
                for(int i=1;i<cols.length;i++){
                    Entry entry=new Entry(cols[i],cols[0]+" "+cols[i],new String[0]);
                    group.add(entry);textIndex.put(entry.glyph,entry);
                }
                textCategories.add(cols[0]);textGroups.add(group);
            }
        }catch(IOException ex){android.util.Log.w("Jora","Emoticons unavailable",ex);}
    }
    List<Entry> emoticons(int group,boolean incognito){
        if(group>0)return textGroups.get(group);
        List<Entry> recent=new ArrayList<>();
        if(!incognito)for(String value:options.get("recentTextFaces","").split("\t")){
            Entry e=textIndex.get(value);if(e!=null)recent.add(e);
        }
        return recent;
    }
    void remember(String glyph){remember(glyph,false);}
    void remember(String glyph,boolean text){
        String key=text?"recentTextFaces":"recent",separator=text?"\t":" ";
        LinkedHashSet<String> recent=new LinkedHashSet<>();
        recent.add(glyph);
        for(String s:options.get(key,"").split(separator))if(!s.isEmpty()&&recent.size()<48)recent.add(s);
        options.set(key,String.join(separator,recent));
    }
    String[] variants(Entry entry){
        Entry base=index.get(entry.glyph);
        if(base==null)return new String[0];
        String[] items=new String[base.tones.length+1];items[0]=base.glyph;
        System.arraycopy(base.tones,0,items,1,base.tones.length);
        return items;
    }
    List<Entry> list(int group,String query,boolean incognito){
        if(query.trim().isEmpty()){
            if(group>0)return groups.get(group);
            LinkedHashSet<String> recent=new LinkedHashSet<>();
            if(!incognito)Collections.addAll(recent,Writing.split(options.get("recent","")));
            if(recent.isEmpty()&&!incognito)Collections.addAll(recent,START);
            List<Entry> items=new ArrayList<>();
            for(String s:recent){
                Entry e=index.get(s);
                if(e!=null)items.add(s.equals(e.glyph)?e:new Entry(s,e.tags,e.tones));
            }
            return items;
        }
        String key=Writing.key(query.trim());
        ArrayList<Entry> result=new ArrayList<>();
        String top=forWord(key);
        if(top!=null&&index.containsKey(top))result.add(index.get(top));
        for(Entry e:all)if(e.tags.contains(key)&&!e.glyph.equals(top))result.add(e);
        return result;
    }
}
