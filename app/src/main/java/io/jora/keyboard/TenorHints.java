package io.jora.keyboard;

import android.content.Context;
import android.content.res.AssetManager;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.tensorflow.lite.Interpreter;

/** Gboard's expression pack runs locally. A completion or reaction becomes a Tenor search
 * only when the user taps it. This class has no reference to a transport or to an editor. */
final class TenorHints {
    private static volatile TenorHints shared;
    private final Map<String,Integer> tokens=new HashMap<>(23000);
    private final String[] concepts=new String[105];
    private final Map<String,String> labels=new HashMap<>(),emoji=new HashMap<>(),bangla=new LinkedHashMap<>();
    private final Map<String,List<String>> exact=new HashMap<>(),suffix=new HashMap<>();
    private final LinkedHashSet<String> queries=new LinkedHashSet<>();
    private float trigger=.57f;
    static TenorHints get(Context ctx)throws IOException{
        TenorHints value=shared;
        if(value==null)synchronized(TenorHints.class){
            if(shared==null)shared=new TenorHints(ctx.getAssets());
            value=shared;
        }
        return value;
    }
    static List<String> completions(String text){
        TenorHints hints=shared;
        return hints==null?Collections.emptyList():hints.complete(text);
    }
    private static BufferedReader reader(AssetManager assets,String path)throws IOException{
        return new BufferedReader(new InputStreamReader(assets.open("tenor/expression."+path),StandardCharsets.UTF_8));
    }
    private TenorHints(AssetManager assets)throws IOException{
        String line;
        try(BufferedReader in=reader(assets,"tokens")){
            for(int i=0;(line=in.readLine())!=null;i++)tokens.put(line,i);
        }
        try(BufferedReader in=reader(assets,"tsv")){
            while((line=in.readLine())!=null){
                String[] v=line.split("\t",-1);
                switch(v[0]){
                    case "V":trigger=Float.parseFloat(v[2]);break;
                    case "C":
                        concepts[Integer.parseInt(v[1])]=v[2];labels.put(v[2],v[3]);
                        for(int i=4;i<v.length;i++)emoji.putIfAbsent(v[i].replace("\ufe0f",""),v[3]);
                        break;
                    case "Q":
                        queries.add("3".equals(v[1])?label(v[2]):v[2]);break;
                    case "M":
                        for(int i=2;i<v.length;i++)if(!v[i].isEmpty())queries.add(v[i]);
                        break;
                    case "R":
                        Map<String,List<String>> rules="1".equals(v[1])?exact:suffix;
                        String concept="17".equals(v[3])?label(v[4]):v[4];
                        if(!concept.isEmpty()&&!"neutral".equals(concept))
                            rules.computeIfAbsent(v[2],key->new ArrayList<>()).add(concept);
                        break;
                }
            }
        }
        if(tokens.size()!=15529||concepts[104]==null||queries.size()<1300)throw new IOException("Incomplete expression tables");
        // The bundled expression graph is English. Keep Bengali searches verbatim and offer
        // matching phrases as additional, independently selectable chips.
        String[] pairs={"শুভ সকাল","good morning","শুভ রাত্রি","good night","শুভ রাত","good night",
            "শুভ জন্মদিন","happy birthday","ধন্যবাদ","thank you","অনেক ধন্যবাদ","thank you so much",
            "ভালোবাসি","love you","ভালবাসি","love you","আমি তোমাকে ভালোবাসি","i love you",
            "ভালোবাসা","love","ভালবাসা","love","হাসি","laughing","হাহা","laughing","হাহাহা","laughing",
            "দুঃখিত","sorry","মন খারাপ","sad","দারুণ","awesome","অসাধারণ","amazing","রাগ","angry",
            "মজা","funny","খুশি","happy","কান্না","crying","অভিনন্দন","congratulations",
            "ঠিক আছে","okay","কেমন আছো","how are you","কেমন আছেন","how are you","হ্যালো","hello",
            "বিদায়","bye","বিদায়","bye","আচ্ছা","okay","হ্যাঁ","yes","না","no","শুভেচ্ছা","greetings",
            "ঈদ মোবারক","eid mubarak","শুভ নববর্ষ","pohela boishakh","আসসালামু আলাইকুম","assalamualaikum",
            "চা","tea","কফি","coffee","ঘুম","sleepy","বাংলাদেশ","bangladesh","বৃষ্টি","rain","বিড়াল","cat"};
        for(int i=0;i<pairs.length;i+=2)bangla.put(pairs[i],pairs[i+1]);
    }
    private String label(String concept){return labels.getOrDefault(concept,concept.replace('_',' '));}
    private static String normal(String s){
        return s.toLowerCase(Locale.ROOT).replace('’','\'').replace("\ufe0f","").replaceAll("[\\p{P}\\s।]+"," ").trim();
    }
    List<String> complete(String text){
        String typed=normal(text);
        if(typed.isEmpty())return Collections.emptyList();
        LinkedHashSet<String> out=new LinkedHashSet<>();
        String match=emoji.get(typed);
        if(match!=null)out.add(match);
        String alias=bangla.get(typed);if(alias!=null)out.add(alias);
        for(String phrase:bangla.keySet())if(phrase.startsWith(typed)&&!phrase.equals(typed))out.add(phrase);
        for(String phrase:queries){
            if(out.size()>=3)break;
            if(phrase.startsWith(typed)&&!phrase.equals(typed))out.add(phrase);
        }
        if(out.size()<3&&exact.containsKey(typed))out.addAll(exact.get(typed));
        out.remove(typed);
        return limited(out,3);
    }
    private static List<String> limited(Set<String> set,int max){
        List<String> list=new ArrayList<>(set);return list.subList(0,Math.min(max,list.size()));
    }
    List<String> reactions(Context ctx,String local){
        String s=normal(local);if(s.isEmpty())return Collections.emptyList();
        LinkedHashSet<String> choices=new LinkedHashSet<>();
        String[] words=s.split(" ");
        String last=words[words.length-1];
        if(emoji.containsKey(last))choices.add(emoji.get(last));
        for(int index=Math.max(0,words.length-6);index<words.length;index++){
            String phrase=String.join(" ",Arrays.copyOfRange(words,index,words.length));
            if(bangla.containsKey(phrase)){choices.add(phrase);choices.add(bangla.get(phrase));break;}
            if(queries.contains(phrase)){choices.add(phrase);break;}
        }
        if(exact.containsKey(s))choices.addAll(exact.get(s));
        if(!Writing.bangla(s)){
            try{
                String hit=neural(Packs.get(ctx),s);if(!hit.isEmpty())choices.add(hit);
            }catch(IOException|LinkageError|RuntimeException unavailable){/* Local rule results still apply. */}
        }
        for(int index=Math.max(0,words.length-4);index<words.length;index++){
            String phrase=String.join(" ",Arrays.copyOfRange(words,index,words.length));
            if(suffix.containsKey(phrase)){choices.addAll(suffix.get(phrase));break;}
        }
        return limited(choices,3);
    }
    /** Resolve output positions by their dimensions because the serving signature is in a
     * different order from the flatbuffer. The 6-value semantic head isn't a query index. */
    String neural(Packs packs,String sentence)throws IOException{
        int[][] input=new int[1][10];input[0][0]=1;
        String[] words=normal(sentence).split(" ");
        int known=0;
        for(int i=Math.max(0,words.length-9),slot=1;i<words.length;i++,slot++){
            int id=tokens.getOrDefault(words[i],2);input[0][slot]=id;
            if(id>2)known++;
        }
        if(known==0)return "";
        float[][] gate=new float[1][3],emotion=new float[1][105];
        try(Interpreter model=packs.graph("tenor/expression")){
            Map<Integer,Object> outputs=new HashMap<>();
            for(int i=0;i<model.getOutputTensorCount();i++){
                int size=model.getOutputTensor(i).numElements();
                if(size==3)outputs.put(i,gate);
                else if(size==105)outputs.put(i,emotion);
            }
            if(outputs.size()!=2)throw new IOException("Unexpected expression graph");
            model.runForMultipleInputsOutputs(new Object[]{input},outputs);
        }
        int best=0;float next=0;
        for(int i=1;i<concepts.length;i++){
            float score=emotion[0][i];
            if(score>emotion[0][best]){next=emotion[0][best];best=i;}
            else next=Math.max(next,score);
        }
        // Jora's own decision rule for showing a chip, never an automatic network request.
        float score=emotion[0][best];
        if(gate[0][0]>=trigger&&score>=.16f||score>=.30f&&score>=next*1.5f)return label(concepts[best]);
        return "";
    }
}
