package io.jora.keyboard;

import java.nio.*;
import java.util.*;

/** Trigram histories in reverse order. Longer matches override shorter ones for the same token. */
final class BanglaContext {
    private final ByteBuffer data;
    private final Lexicon lex;
    private final int tree,spans,labels,arcs,back,weights,mapping,states;
    BanglaContext(ByteBuffer file,Lexicon lexicon) {
        lex=lexicon;
        data=file.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN);
        if(data.getInt(0)!=0x3143524a)throw new IllegalArgumentException("Wrong context pack");
        states=data.getInt(4);
        int arcCount=data.getInt(8);
        tree=16;
        spans=tree+(states+1)*4;
        labels=spans+(states+1)*4;
        arcs=labels+(states+1)*2;
        back=arcs+arcCount*2;
        weights=back+states+1;
        mapping=weights+arcCount+1;
        if(mapping+data.getInt(12)*4!=data.limit())throw new IllegalArgumentException("Truncated context");
    }
    private int index(int array,int state){return data.getInt(array+4*state);}
    private int locate(int array,int start,int end,int label){
        int lo=start,hi=end-1;
        while(lo<=hi){
            int m=(lo+hi)>>>1;
            int x=data.getChar(array+2*m);
            if(x<label)lo=m+1;
            else if(x>label)hi=m-1;
            else return m;
        }
        return -1;
    }
    int[] history(String[] words) {
        int[] result=new int[2];
        int parent=0,n=0;
        for(int j=words.length-1;j>=0 && n<2;j--) {
            int c=lex.code(lex.find(Writing.key(words[j])));
            if(c<=0)break;
            int next=locate(labels,index(tree,parent),index(tree,parent+1),c);
            if(next<0)break;
            result[n++]=parent=next;
        }
        return Arrays.copyOf(result,n);
    }
    int cost(int[] path,int id) {
        int c=lex.code(id);
        if(c==0)return lex.cost(id);
        int penalty=0;
        for(int i=path.length-1;i>=0;i--){
            int s=path[i];
            int a=locate(arcs,index(spans,s),index(spans,s+1),c);
            if(a>=0)return penalty+(data.get(weights+a)&255);
            penalty+=Math.min(48,data.get(back+s)&255);
        }
        return penalty+lex.cost(id);
    }
    private static final class Arc implements Comparable<Arc>{
        final int id,score;
        Arc(int word,int rank){id=word;score=rank;}
        public int compareTo(Arc b){return score!=b.score?b.score-score:b.id-id;}
    }
    List<String> next(String[] words,int max) {
        int[] path=history(words);
        if(path.length==0)return Collections.emptyList();
        PriorityQueue<Arc> top=new PriorityQueue<>();
        int penalty=0;
        for(int i=path.length-1;i>=0;i--){
            int s=path[i];
            for(int a=index(spans,s),end=index(spans,s+1);a<end;a++){
                int score=penalty+(data.get(weights+a)&255);
                if(top.size()>=max && score>top.peek().score)continue;
                int label=data.getChar(arcs+a*2);
                if(i==0&&path.length==2&&locate(arcs,index(spans,path[1]),index(spans,path[1]+1),label)>=0)continue;
                int id=index(mapping,label);
                if(id<0)continue;
                top.add(new Arc(id,score));
                if(top.size()>max)top.remove();
            }
            penalty+=Math.max(9,Math.min(48,data.get(back+s)&255));
        }
        LinkedList<String> out=new LinkedList<>();
        while(!top.isEmpty())out.addFirst(lex.form(top.remove().id));
        return out;
    }
}
