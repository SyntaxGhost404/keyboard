package io.jora.keyboard;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Companion artwork and controls. This deliberately has its own palette and type scale. */
final class Studio {
    static final int PAPER=0xfffbf8f2,INK=0xff22233f,MUTED=0xff686875,LINE=0xffdfdcd5,
            POP=0xffff6544,RUST=0xffb4341e,BUTTER=0xffffdf92,
            BLUSH=0xffffdfd4,MINT=0xffcce7dc,ICE=0xffdae3ff,OLIVE=0xff335e51;
    final Typeface body,strong,display,bangla;
    final Context c;
    final float d;
    Studio(Context ctx){
        c=ctx;d=c.getResources().getDisplayMetrics().density;
        body=font("body");strong=font("strong");display=font("display");bangla=font("bangla");
    }
    Typeface font(String id){return Typeface.createFromAsset(c.getAssets(),"type/"+id+".ttf");}
    int px(float v){return Math.round(d*v);}
    GradientDrawable paper(int fill,float curve,int border) {
        GradientDrawable b=new GradientDrawable();b.setColor(fill);b.setCornerRadius(d*curve);
        if(border!=0)b.setStroke(Math.max(1,px(1)),border);
        return b;
    }
    Drawable tactile(int fill,int down,float curve,int border){
        StateListDrawable bg=new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed},paper(down,curve,border));
        bg.addState(new int[]{android.R.attr.state_focused},paper(down,curve,INK));
        bg.addState(new int[]{},paper(fill,curve,border));
        return bg;
    }
    final class Icon extends View {
        final String symbol;final float size;final int color;
        private final Ink ink=new Ink();
        private final Drawable discord;
        Icon(String s,float scale,int argb){
            super(c);size=d*scale;symbol=s;color=argb;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            discord=s.equals("discord")?c.getDrawable(R.drawable.ime_discord).mutate():null;
            if(discord!=null)discord.setTint(color);
        }
        @Override protected void onDraw(Canvas canvas){
            if(discord!=null){
                int x=Math.round((getWidth()-size)/2),y=Math.round((getHeight()-size)/2);
                discord.setBounds(x,y,x+Math.round(size),y+Math.round(size));discord.draw(canvas);
            }else ink.draw(canvas,symbol,getWidth()/2f,getHeight()/2f,size,color);
        }
    }
    final class Toggle extends View {
        private boolean checked;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Toggle(boolean active){super(c);checked=active;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void change(boolean on){checked=on;invalidate();}
        @Override protected void onDraw(Canvas canvas){
            float x=getWidth()/2f,y=getHeight()/2f;
            paint.setColor(checked?INK:0xffd5d3cd);
            canvas.drawRoundRect(x-21*d,y-12*d,x+21*d,y+12*d,12*d,12*d,paint);
            paint.setColor(checked?BUTTER:Color.WHITE);
            canvas.drawCircle(x+(checked?9:-9)*d,y,8.3f*d,paint);
        }
    }
    final class Badge extends View {
        final int[] palette;
        Badge(int[] colours){super(c);palette=colours;}
        @Override protected void onDraw(Canvas canvas){
            float w=getWidth(),h=getHeight(),gap=2.6f*d;
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(palette[0]);canvas.drawRoundRect(0,0,w,h,11*d,11*d,p);
            float x=gap*2.1f,y=gap*2.1f;
            float width=(w-2*x-4*gap)/5f,height=(h-y*2-2*gap)/3f;
            for(int i=0;i<15;i++){
                p.setColor(palette[i==14?3:i==10||i==9?2:1]);
                if(i==12||i==13)continue;
                float l=x+(i%5)*(width+gap),t=y+(i/5)*(height+gap);
                canvas.drawRoundRect(l,t,l+width+(i==11?2*(width+gap):0),t+height,
                        i==14||i==10?height/2:d*2,i==14||i==10?height/2:d*2,p);
            }
        }
    }
    /** Original two-language keycap illustration, drawn at device resolution. */
    final class PairPrint extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        private final Path path=new Path();
        PairPrint(){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        private void fill(int color){p.setStyle(Paint.Style.FILL);p.setColor(color);}
        private void stroke(int color,float width){
            p.setStyle(Paint.Style.STROKE);p.setColor(color);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);
        }
        private void star(Canvas canvas,float x,float y,float r,int color){
            path.rewind();path.moveTo(x,y-r);
            path.quadTo(x+.08f*r,y-.1f*r,x+r,y);
            path.quadTo(x+.08f*r,y+.1f*r,x,y+r);
            path.quadTo(x-.08f*r,y+.1f*r,x-r,y);
            path.quadTo(x-.08f*r,y-.1f*r,x,y-r);fill(color);canvas.drawPath(path,p);
        }
        private void cap(Canvas canvas,float x,float y,float angle,String text,boolean bn){
            int save=canvas.save();
            canvas.translate(x,y);canvas.rotate(angle);
            fill(0x690f1028);canvas.drawRoundRect(-41,-32,44,51,17,17,p);
            fill(bn?0xffaa392b:0xffd59c42);canvas.drawRoundRect(-41,-36,41,46,17,17,p);
            fill(bn?POP:BUTTER);canvas.drawRoundRect(-41,-42,41,38,17,17,p);
            fill(bn?0xffff7954:0xffffe7aa);canvas.drawRoundRect(-36,-37,36,33,13,13,p);
            stroke(bn?0xffffa080:0xfffff1c9,1.3f);
            canvas.drawRoundRect(-35.5f,-36.5f,35.5f,32.5f,12.5f,12.5f,p);
            fill(INK);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(bn?47:48);p.setTypeface(bn?bangla:display);
            Rect area=new Rect();p.getTextBounds(text,0,text.length(),area);canvas.drawText(text,0,-2-area.exactCenterY(),p);
            canvas.restoreToCount(save);
        }
        @Override protected void onDraw(Canvas canvas){
            float w=getWidth(),h=getHeight();
            Path clip=new Path();clip.addRoundRect(0,0,w,h,22*d,22*d,Path.Direction.CW);
            canvas.clipPath(clip);canvas.drawColor(INK);
            float scale=Math.min(w/304,h/152);
            canvas.translate(w/2,h/2);canvas.scale(scale,scale);
            // Offset ink lines and flecks are part of the print.
            stroke(0xff51567d,1.2f);
            for(int i=0;i<5;i++){
                path.rewind();path.moveTo(-400,-30+7*i);path.cubicTo(-150,-92+i*5,-202,80+i*7,-89,31+i*6);
                path.cubicTo(-40,9+i*5,18,-30+5*i,81,-29+i*5);
                path.cubicTo(180,-28+5*i,115,77+i*7,400,6+5*i);canvas.drawPath(path,p);
            }
            int save=canvas.save();canvas.rotate(-14);
            stroke(0xffeee6d8,1.45f);canvas.drawOval(-127,-45,127,46,p);
            fill(PAPER);canvas.drawCircle(-119,-16,3.5f,p);
            fill(POP);canvas.drawCircle(119,16,5,p);
            canvas.restoreToCount(save);
            fill(0xff56577c);canvas.drawCircle(91,40,2,p);canvas.drawCircle(74,54,1.7f,p);
            star(canvas,97,-42,11,BUTTER);star(canvas,110,-57,4,PAPER);
            star(canvas,-103,30,13,POP);star(canvas,-122,44,5,BUTTER);
            cap(canvas,-39,-9,-12,"A",false);
            cap(canvas,38,4,11,"অ",true);
            star(canvas,1,-54,7,PAPER);
            stroke(PAPER,2);canvas.drawLine(-96,-24,-104,-27,p);canvas.drawLine(-92,-31,-97,-39,p);
            canvas.drawLine(93,16,102,20,p);canvas.drawLine(89,25,94,32,p);
        }
    }
}
