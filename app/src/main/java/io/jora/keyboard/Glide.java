package io.jora.keyboard;

import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * A gesture is a polyline in physical key coordinates. Search the trie while pruning
 * off-path prefixes, then compare arc-length samples. Pauses need no extra letters.
 */
final class Glide {
    static final class Trace {
        final float[] x=new float[512],y=new float[512],distance=new float[512];
        int count;
        float length;
        void point(float px,float py){
            if(count==x.length)return;
            if(count!=0){
                float dx=px-x[count-1],dy=py-y[count-1],d=(float)Math.sqrt(dx*dx+dy*dy);
                if(d<0.09f)return;
                length+=d;
            }
            x[count]=px;y[count]=py;distance[count++]=length;
        }
        void sample(float[] sx,float[] sy){
            int j=1;
            for(int i=0;i<sx.length;i++){
                float pos=i*length/(sx.length-1);
                while(j<count-1&&distance[j]<pos)j++;
                float alpha=(pos-distance[j-1])/(distance[j]-distance[j-1]);
                sx[i]=x[j-1]+(x[j]-x[j-1])*alpha;sy[i]=y[j-1]+(y[j]-y[j-1])*alpha;
            }
        }
    }
    static List<String> decode(Trace t,Suggest engine,List<String> predicted,BooleanSupplier cancel) {
        if(t.count<2||t.length<1.0f)return Collections.emptyList();
        Glide search=new Glide(t,engine.lex,cancel);
        search.visit(0,0,0,0);
        ArrayList<Suggest.Pick> rank=new ArrayList<>();
        for(Candidate c:search.results){
            String word=engine.lex.form(c.id);
            int boost=predicted.indexOf(word);
            rank.add(new Suggest.Pick(word,c.cost-(boost<0?0:Math.max(8,45-boost*2))));
        }
        rank.sort(Comparator.comparingInt(p->p.score));
        ArrayList<String> result=new ArrayList<>();
        for(Suggest.Pick r:rank){
            if(result.size()==7||r.score>rank.get(0).score+220)break;
            if(!result.contains(r.text))result.add(r.text);
        }
        return result;
    }
    private static final class Candidate {
        final int id,cost;
        Candidate(int id,int cost){this.id=id;this.cost=cost;}
    }
    private final PriorityQueue<Candidate> results=new PriorityQueue<>((a,b)->b.cost-a.cost);
    private final Trace input;
    private final Lexicon lex;
    private final BooleanSupplier stop;
    private final float[] px=new float[24],py=new float[24],tx=new float[24],ty=new float[24];
    private final float[] radius=new float[240];
    private final Trace model=new Trace();
    private int visits;
    private Glide(Trace t,Lexicon l,BooleanSupplier cancelled){
        input=t;lex=l;stop=cancelled;t.sample(px,py);
        Arrays.fill(radius,-1f);
    }
    private float distance(int x,int y){
        int index=x+y*20;
        if(radius[index]>=0)return radius[index];
        float best=Float.MAX_VALUE;
        for(int i=1;i<input.count;i++){
            float ax=x-input.x[i-1],ay=y-input.y[i-1];
            float vx=input.x[i]-input.x[i-1],vy=input.y[i]-input.y[i-1];
            float f=Math.max(0,Math.min(1,(ax*vx+ay*vy)/(vx*vx+vy*vy)));
            best=Math.min(best,sq(ax-f*vx)+sq(ay-f*vy));
        }
        return radius[index]=best;
    }
    private static float sq(float x){return x*x;}
    static char mapped(char c){
        if("ঁংঃ".indexOf(c)!=-1)return '্';
        return c;
    }
    private void visit(int node,int depth,float start,float miss){
        if(depth>22||visits>70000||stop.getAsBoolean())return;
        int last=input.count-1;
        for(int n=lex.first(node),end=lex.first(node+1);n<end;n++){
            visits++;
            char c=mapped(lex.letter(n));
            int x=Keys.x(c),y=Keys.y(c);
            if(x<0){
                if(depth!=0&&(c=='\''||c=='’'||c=='়'||c=='-'||c=='\u200c'||c=='\u200d'))
                    visit(n,depth+1,start,miss+0.18f);
                continue;
            }
            float begin=depth==0?sq(input.x[0]-x)+sq(input.y[0]-y):start;
            if(begin>4.8f)continue;
            float d=distance(x,y);
            if(d>4.8f)continue;
            int count=model.count;
            float len=model.length;
            model.point(x,y);
            if(model.length<input.length*1.6f+6){
                float finish=sq(x-input.x[last])+sq(y-input.y[last]);
                float missed=miss+d;
                int id=lex.term(n);
                if(id>=0&&finish<5f&&model.count>=2&&model.length*1.75f+4>input.length){
                    model.sample(tx,ty);
                    float error=0;
                    for(int i=0;i<tx.length;i++)error+=sq(tx[i]-px[i])+sq(ty[i]-py[i]);
                    int score=(int)(error*4+(begin+finish)*32+14*missed+12*Math.abs(input.length-model.length)
                            +lex.cost(id)*0.68);
                    if(results.size()<44||score<results.peek().cost){
                        results.offer(new Candidate(id,score));
                        if(results.size()>44)results.poll();
                    }
                }
                visit(n,depth+1,begin,missed);
            }
            model.count=count;model.length=len;
        }
    }
    private Glide(){throw new AssertionError();}
}
