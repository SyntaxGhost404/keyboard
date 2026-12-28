package io.jora.keyboard;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Immutable packed trie. The same pages can be shared by IME and checker sessions. */
final class Lexicon {
    final int count;
    final boolean bn;
    private final ByteBuffer bytes;
    private final int edges,letters,leaves,minimum,rows,strings;

    Lexicon(ByteBuffer data,boolean bangla) {
        bytes=data.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN);
        bn=bangla;
        if(bytes.getInt(0)!=0x314c524a)throw new IllegalArgumentException("Bad word index");
        count=bytes.getInt(4);
        int nodes=bytes.getInt(8);
        edges=12;
        letters=edges+(nodes+1)*4;
        leaves=letters+nodes*2;
        minimum=leaves+nodes*4;
        rows=minimum+nodes;
        strings=rows+count*7+4;
        if(strings+bytes.getInt(strings-4)!=bytes.limit())throw new IllegalArgumentException("Truncated index");
    }
    int first(int node){return bytes.getInt(edges+4*node);}
    char letter(int node){return bytes.getChar(letters+2*node);}
    int term(int node){return bytes.getInt(leaves+4*node);}
    int minCost(int node){return bytes.get(minimum+node)&255;}
    int cost(int id){return id<0?255:bytes.get(rows+id*7+6)&255;}
    int code(int id){return id<0?0:bytes.getChar(rows+id*7+4);}
    String form(int id){
        if(id<0||id>=count)return "";
        int offset=bytes.getInt(rows+id*7);
        byte[] buf=new byte[bytes.getInt(rows+(id+1)*7)-offset];
        ByteBuffer b=bytes.duplicate();
        b.position(strings+offset);b.get(buf);
        return new String(buf,StandardCharsets.UTF_8);
    }
    int next(int node,char c){
        int a=first(node),b=first(node+1)-1;
        while(a<=b){
            int m=(a+b)>>>1;
            char edge=letter(m);
            if(edge<c)a=m+1;
            else if(edge>c)b=m-1;
            else return m;
        }
        return -1;
    }
    int walk(String key) {
        int n=0;
        for(int i=0;i<key.length()&&n>=0;i++)n=next(n,key.charAt(i));
        return n;
    }
    int find(String key){int n=walk(key);return n<0?-1:term(n);}
    boolean has(String word){return find(Writing.key(word))>=0;}

    interface Match {void offer(int id,int penalty);}
    private static final class Branch implements Comparable<Branch> {
        final int n,extra,estimate;
        Branch(int node,int depth,int cost){n=node;extra=depth;estimate=cost+depth*5;}
        public int compareTo(Branch b){return estimate!=b.estimate?estimate-b.estimate:n-b.n;}
    }
    void complete(String prefix,int limit,Match receiver){
        int n=walk(prefix);
        if(n<0)return;
        PriorityQueue<Branch> q=new PriorityQueue<>();
        q.add(new Branch(n,0,minCost(n)));
        int visited=0,left=limit;
        while(!q.isEmpty() && visited++<800 && left>0) {
            Branch b=q.remove();
            int id=term(b.n);
            if(id>=0 && b.extra>0) {
                receiver.offer(id,b.extra*5);
                left--;
            }
            for(int p=first(b.n),end=first(b.n+1);p<end;p++)
                q.add(new Branch(p,b.extra+1,minCost(p)));
        }
    }

    /** Banded, keyboard-weighted Damerau edit search. No scan through the vocabulary. */
    void nearby(String key,int budget,Match receiver,BooleanSupplier cancelled) {
        if(key.length()<2 || key.length()>32 || budget<=0)return;
        new Search(key,budget,receiver,cancelled).visit(0,0);
    }
    private final class Search {
        final char[] word;
        final int[][] grid;
        final Match match;
        final BooleanSupplier cancelled;
        final int cap,limit;
        int visited;
        Search(String s,int budget,Match sink,BooleanSupplier cancel){
            word=s.toCharArray();cap=budget;match=sink;cancelled=cancel;
            grid=new int[word.length+5][word.length+1];
            for(int i=0;i<=word.length;i++)grid[0][i]=i*10;
            limit=budget>15?17000:5200;
        }
        void visit(int node,int depth){
            final int len=word.length;
            if(depth>=len+3||visited>limit)return;
            int[] prev=grid[depth],row=grid[depth+1];
            for(int k=first(node),end=first(node+1);k<end;k++){
                if(++visited>limit||((visited&127)==0&&cancelled.getAsBoolean()))return;
                char c=letter(k);
                int best=row[0]=(depth+1)*10;
                for(int i=1;i<=len;i++){
                    char t=word[i-1];
                    int v=prev[i-1]+(c==t?0:Keys.cost(c,t,bn));
                    v=Math.min(v,Math.min(row[i-1]+10,prev[i]+(c=='\''?5:10)));
                    if(depth>0&&i>1&&c==word[i-2]&&letter(node)==t)
                        v=Math.min(v,grid[depth-1][i-2]+7);
                    row[i]=v;
                    if(v<best)best=v;
                }
                if(row[len]<=cap&&row[len]>0){
                    int id=term(k);
                    if(id>=0)match.offer(id,row[len]);
                }
                if(best<=cap)visit(k,depth+1);
            }
        }
    }
}
