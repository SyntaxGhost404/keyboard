package io.jora.keyboard;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.util.Log;
import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import org.tensorflow.lite.Interpreter;

/** All heavy work stays off the IME's main looper. Only the word indices are shared. */
final class Packs {
    private static volatile Packs shared;
    static Packs get(Context ctx) {
        Packs value=shared;
        if(value==null)synchronized(Packs.class){
            if(shared==null)shared=new Packs(ctx.getApplicationContext().getAssets());
            value=shared;
        }
        return value;
    }

    final Suggest en,bn;
    private final AssetManager assets;
    private Packs(AssetManager src) {
        assets=src;
        try{
            en=new Suggest(new Lexicon(map("en.lex"),false),null);
            Lexicon bangla=new Lexicon(map("bn.lex"),true);
            bn=new Suggest(bangla,new BanglaContext(map("bn.ctx"),bangla));
        }catch(IOException e){throw new IllegalStateException("Missing bundled word index",e);}
    }
    Suggest engine(boolean bangla){return bangla?bn:en;}

    private MappedByteBuffer map(String path)throws IOException {
        try(AssetFileDescriptor fd=assets.openFd(path);
            FileInputStream in=new FileInputStream(fd.getFileDescriptor())){
            return in.getChannel().map(FileChannel.MapMode.READ_ONLY,fd.getStartOffset(),fd.getLength());
        }
    }
    private String[] vocab(String path,int expected)throws IOException{
        String[] labels=new String[expected];
        try(BufferedReader in=new BufferedReader(new InputStreamReader(assets.open(path),StandardCharsets.UTF_8))){
            for(int i=0;i<labels.length;i++) {
                labels[i]=in.readLine();
                if(labels[i]==null)throw new IOException("Incomplete token table");
            }
        }
        return labels;
    }
    private Interpreter graph(String file)throws IOException{
        Interpreter.Options o=new Interpreter.Options();
        o.setNumThreads(1);
        o.setUseXNNPACK(false);
        return new Interpreter(map(file+".tflite"),o);
    }
    static final class Session implements AutoCloseable {
        private final Packs packs;
        private final Map<String,Integer> ids=new HashMap<>(41000);
        private Interpreter next;
        private String[] tokens;
        private final float[][] out=new float[1][30004];
        private final int[] input=new int[1];
        private String lastHistory=null;
        private List<String> last=Collections.emptyList();
        private boolean failed;
        Session(Packs sets){packs=sets;}
        private void load()throws IOException{
            if(next!=null)return;
            tokens=packs.vocab("en.tokens",30004);
            for(int i=3;i<tokens.length;i++) ids.put(tokens[i],i);
            next=packs.graph("en.next");
        }
        private void step(int id){input[0]=id;next.run(input,out);}
        List<String> next(String history,boolean bn,BooleanSupplier cancelled){
            String signature=(bn?"B":"E")+history;
            if(signature.equals(lastHistory))return last;
            String[] words=Writing.split(history);
            List<String> result;
            if(bn)result=packs.bn.context.next(words,24);
            else if(failed)result=fallback(words);
            else try{
                load();
                next.resetVariableTensors();
                step(1);
                for(int i=Math.max(0,words.length-10);i<words.length;i++){
                    if(cancelled.getAsBoolean())return Collections.emptyList();
                    Integer id=ids.get(words[i]);
                    if(id==null)id=ids.get(Writing.key(words[i]));
                    step(id==null?0:id);
                }
                int[] best=new int[26];
                int length=0;
                for(int i=3;i<tokens.length;i++){
                    float score=out[0][i];
                    if(!Float.isFinite(score)||length==best.length&&score<=out[0][best[length-1]])continue;
                    if(!Writing.simpleWord(tokens[i]))continue;
                    int j=Math.min(length,best.length-1);
                    while(j>0&&score>out[0][best[j-1]]){best[j]=best[j-1];j--;}
                    best[j]=i;length=Math.min(length+1,best.length);
                }
                ArrayList<String> selected=new ArrayList<>();
                for(int i=0;i<length;i++)selected.add(tokens[best[i]]);
                result=selected;
            }catch(IOException|RuntimeException|LinkageError e){
                failed=true;
                Log.w("Jora","UK neural prediction unavailable, using context fallback",e);
                result=fallback(words);
            }
            if(cancelled.getAsBoolean())return Collections.emptyList();
            lastHistory=signature;
            last=result;
            return result;
        }
        boolean ready(){return next!=null&&!failed;}
        void clear(){
            lastHistory=null;last=Collections.emptyList();
            if(next!=null&&!failed)next.resetVariableTensors();
        }
        @Override public void close(){if(next!=null){next.close();next=null;}ids.clear();tokens=null;last=Collections.emptyList();lastHistory=null;}
        private List<String> fallback(String[] words){
            String last=words.length==0?"":Writing.key(words[words.length-1]);
            ArrayList<String> results=new ArrayList<>();
            switch(last){
                case "i":Collections.addAll(results,"am","will","think","would","have");break;
                case "you":Collections.addAll(results,"are","can","have","know","will");break;
                case "how":Collections.addAll(results,"are","much","do","about");break;
                case "to":Collections.addAll(results,"be","the","see","do","get");break;
                case "thank":Collections.addAll(results,"you","goodness","everyone");break;
                case "see":Collections.addAll(results,"you","the","what");break;
                case "my":Collections.addAll(results,"way","own","phone","friend");break;
                case "the":Collections.addAll(results,"same","first","best","other","next");break;
                case "good":Collections.addAll(results,"morning","night","luck","evening");break;
                case "are":Collections.addAll(results,"you","the","we","not");break;
                default:packs.en.lex.complete("",14,(id,p)->results.add(packs.en.lex.form(id)));
            }
            return results;
        }
    }

    /** Experimental grammar pipeline, instantiated lazily on a dedicated worker. */
    static final class Proofreader implements AutoCloseable {
        private final Packs packs;
        private Interpreter encoder,init,decoder;
        private final HashMap<String,Integer> ids=new HashMap<>(24000);
        private String[] table;
        private boolean unavailable;
        private final float[][] scores=new float[1][16000];
        Proofreader(Packs p){packs=p;}
        private void load()throws IOException{
            if(decoder!=null)return;
            table=packs.vocab("grammar.tokens",16000);
            for(int i=4;i<table.length;i++)ids.put(table[i],i);
            encoder=packs.graph("encoder");
            init=packs.graph("decoder_init");
            decoder=packs.graph("decoder_step");
        }
        private int[] tokens(String sentence){
            String clean=sentence.replaceAll("([.,?!])"," $1 ").trim();
            ArrayList<Integer> list=new ArrayList<>();
            for(String word:Writing.split(clean)){
                String w="▁"+word;
                for(int p=0;p<w.length();){
                    int to=w.length();
                    Integer val=null;
                    while(to>p && (val=ids.get(w.substring(p,to)))==null)to--;
                    if(val==null||list.size()>=36)return null;
                    list.add(val);p=to;
                }
            }
            int[] result=new int[list.size()+2];
            result[0]=3;result[result.length-1]=2;
            for(int i=0;i<list.size();i++)result[i+1]=list.get(list.size()-i-1);
            return result;
        }
        static Map<Integer,Object> outputs(Object... values){
            Map<Integer,Object> map=new HashMap<>();
            for(int i=0;i<values.length;i++)if(values[i]!=null)map.put(i,values[i]);
            return map;
        }
        boolean ready(){return decoder!=null&&!unavailable;}
        String generate(String text,BooleanSupplier stop){
            if(unavailable||text.length()>160||text.length()<5||!text.matches("[A-Za-z ,.?!]+")||stop.getAsBoolean())return text;
            try {
                load();
                int[] source=tokens(text);
                if(source==null||stop.getAsBoolean())return text;
                int n=source.length;
                float[][] pad=new float[1][n],cc=new float[1][384];
                float[][][] enc=new float[1][n][384],vec=new float[1][n][384];
                encoder.runForMultipleInputsOutputs(new Object[]{new int[][]{source},pad},outputs((Object)enc));
                if(stop.getAsBoolean())return text;
                init.runForMultipleInputsOutputs(new Object[]{new int[]{1},pad,enc},outputs(null,vec,cc));
                float[][][] state=new float[5][1][384],next=new float[5][1][384];
                state[4]=cc;
                int[][] prev={{1}};
                StringBuilder out=new StringBuilder();
                for(int i=0;i<n*2+4;i++){
                    if(stop.getAsBoolean())return text;
                    decoder.runForMultipleInputsOutputs(new Object[]{prev,vec,enc,pad,state[0],state[1],state[2],state[3],state[4]},
                            outputs(null,scores,next[0],next[1],next[2],next[3],next[4]));
                    float[][][] swap=state;state=next;next=swap;
                    int choice=0;
                    for(int j=1;j<table.length;j++)if(scores[0][j]>scores[0][choice])choice=j;
                    if(choice==2){
                        String result=out.toString().replace('▁',' ').trim().replaceAll(" +([.,?!])","$1");
                        return result.isEmpty()?text:result;
                    }
                    if(choice<4)return text;
                    out.append(table[choice]);
                    prev[0][0]=choice;
                }
            }catch(RuntimeException|IOException|LinkageError e){
                unavailable=true;
                Log.w("Jora","Neural proofreader unavailable, retaining language rules",e);
                close();
            }
            return text;
        }
        Grammar.Edit review(String s,BooleanSupplier stop) {
            Grammar.Edit rule=Grammar.inspect(s,Writing.bangla(s));
            if(rule!=null || Writing.bangla(s) || stop.getAsBoolean())return rule;
            String improved=generate(s,stop);
            if(stop.getAsBoolean() || s.equals(improved)||Math.abs(s.length()-improved.length())>14)return null;
            for(String keep:new String[]{"colour","licence","organise","programme","favourite","centre","travelling","practise","theatre","cancelled"})
                if(Writing.key(s).contains(keep)&&!Writing.key(improved).contains(keep))return null;
            if(Writing.key(s).matches(".*\\b(team|family|government|staff) are\\b.*"))return null;
            Grammar.Edit edit=Grammar.diff(s,improved);
            return edit!=null && edit.end-edit.start<=28 && edit.replacement.length()<=28 ? edit : null;
        }
        @Override public void close(){
            if(encoder!=null)encoder.close();
            if(decoder!=null)decoder.close();
            if(init!=null)init.close();
            encoder=decoder=init=null;table=null;ids.clear();
        }
    }
}
