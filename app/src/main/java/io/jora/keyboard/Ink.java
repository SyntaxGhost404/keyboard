package io.jora.keyboard;

import android.graphics.*;
import java.util.*;

/** Small 24-unit line drawings used by the IME and the studio. */
final class Ink {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private Canvas c;
    private void line(float x,float y,float b,float d){c.drawLine(x,y,b,d,p);}
    private void circle(float x,float y,float r){c.drawCircle(x,y,r,p);}
    private void box(float x,float y,float r,float b,float rad){c.drawRoundRect(x,y,r,b,rad,rad,p);}
    private void mark(float x,float y,float rad){fill();circle(x,y,rad);stroke();}
    private void arc(float l,float t,float r,float b,float from,float angle){c.drawArc(l,t,r,b,from,angle,false,p);}
    private void poly(float... coords) {
        path.rewind();path.moveTo(coords[0],coords[1]);
        for(int i=2;i<coords.length;i+=2)path.lineTo(coords[i],coords[i+1]);
        c.drawPath(path,p);
    }
    private void outline(float... coords){
        poly(coords);path.close();c.drawPath(path,p);
    }
    private void fill(){p.setStyle(Paint.Style.FILL);}
    private void stroke(){p.setStyle(Paint.Style.STROKE);}
    private void text(String s,float size){
        fill();p.setTextSize(size);p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        c.drawText(s,12,12-(p.ascent()+p.descent())/2,p);
        stroke();
    }
    void draw(Canvas canvas,String icon,float x,float y,float size,int colour){
        if(icon==null)return;
        c=canvas;
        int save=c.save();
        c.translate(x,y);c.scale(size/24,size/24);c.translate(-12,-12);
        p.setColor(colour);p.setStrokeWidth(1.85f);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);stroke();
        switch(icon){
            case "refresh":
                arc(4,4,20,20,-8,310);poly(12.8f,8,19,8,19,1.8f);break;
            case "tools":case "all":
                if(icon.equals("tools"))fill();
                box(3,3,10,10,1.45f);box(14,3,21,10,1.45f);
                box(3,14,10,21,1.45f);box(14,14,21,21,1.45f);break;
            case "left":case "right":case "up":case "down":case "back":case "next":
                if(icon.equals("left")||icon.equals("back"))c.rotate(180,12,12);
                if(icon.equals("up"))c.rotate(-90,12,12);
                if(icon.equals("down"))c.rotate(90,12,12);
                line(3,12,20,12);poly(13,5,20,12,13,19);break;
            case "chev":poly(9,6,15,12,9,18);break;
            case "reverse":poly(15,6,9,12,15,18);break;
            case "expand":poly(5,9,12,16,19,9);break;
            case "collapse":poly(5,15,12,8,19,15);break;
            case "joiner":
                fill();
                for(int i=0;i<5;i++)c.drawRect(11,1+4.7f*i,13,4+4.7f*i,p);
                outline(.5f,12,5,7.5f,5,16.5f,.5f,12);
                outline(23.5f,12,19,7.5f,19,16.5f,23.5f,12);
                break;
            case "unpin":
                poly(8,5,8,4,17,4,17,11);line(6,4,19,4);
                poly(7,10,7,12,5,15,13,15);line(12,15,12,21);
                line(3,3,21,21);break;
            case "shift":case "upper":case "lock":
                if(!icon.equals("shift"))fill();
                if(icon.equals("lock"))c.translate(0,-1.5f);
                outline(2.5f,12,12,2.5f,21.5f,12,17,12,17,20,7,20,7,12,2.5f,12);
                if(icon.equals("lock"))box(6,22,18,24,1);break;
            case "del":
                outline(2,12,8,4.5f,21.5f,4.5f,21.5f,19.5f,8,19.5f,2,12);
                line(11,9,17,15);line(17,9,11,15);break;
            case "enter":poly(20,5,20,14,4,14);poly(9,9,4,14,9,19);break;
            case "search":circle(10,10,6.7f);line(15,15,21,21);break;
            case "send":outline(2.5f,3,22,12,2.5f,21,5,12,2.5f,3);line(5,12,14.5f,12);break;
            case "done":case "check":p.setStrokeWidth(2.5f);poly(3.5f,12,9,17.5f,20,6.5f);break;
            case "close":line(5,5,19,19);line(19,5,5,19);break;
            case "plus":line(4,12,20,12);line(12,4,12,20);break;
            case "minus":line(4,12,20,12);break;
            case "globe":
                circle(12,12,9.5f);line(3,12,21,12);c.drawOval(8,2.5f,16,21.5f,p);break;
            case "mic":
                box(9,2,15,14,3);arc(5.4f,5,18.6f,18,0,180);line(12,18,12,22);break;
            case "smile":case "emoji":
                circle(12,12,9.1f);mark(8.7f,9.8f,1.3f);mark(15.3f,9.8f,1.3f);
                arc(6.7f,6.8f,17.3f,17.2f,26,128);break;
            case "stickers":
                path.rewind();path.moveTo(4,6);path.quadTo(4,3,7,3);path.lineTo(17,3);path.quadTo(21,3,21,7);
                path.lineTo(21,14);path.lineTo(14,21);path.lineTo(7,21);path.quadTo(4,21,4,18);path.close();c.drawPath(path,p);
                poly(14,21,14,14,21,14);mark(9,9,1.1f);mark(15,9,1.1f);arc(7,8,15,15,72,77);break;
            case "gif":box(1,4.5f,23,19.5f,3);text("GIF",9);break;
            case "clip":
                poly(8,4.5f,4.5f,4.5f,4.5f,21,19.5f,21,19.5f,4.5f,16,4.5f);
                box(8,2,16,7,1.5f);line(8.5f,12,15.5f,12);line(8.5f,16,14,16);break;
            case "copy":box(7,7,21,21,2);poly(3,16,3,3,16,3);break;
            case "cut":circle(6,6,3);circle(6,18,3);line(8,8,20,20);line(8,16,20,4);break;
            case "paste":box(4,5,20,21,1.8f);box(8,2,16,5,1);line(12,8,12,17);poly(8,13,12,17,16,13);break;
            case "delete":poly(5.5f,6,6.5f,21,17.5f,21,18.5f,6);line(3.5f,6,20.5f,6);
                poly(9,5,9,2.5f,15,2.5f,15,5);line(10,10,10,17);line(14,10,14,17);break;
            case "pin":c.rotate(35,12,12);outline(7,3,17,3,15,5,15,11,19,15,5,15,9,11,9,5,7,3);line(12,15,12,22);break;
            case "settings":
                circle(12,12,3.25f);
                path.rewind();
                for(int i=0;i<8;i++)for(int j=0;j<4;j++){
                    double a=Math.PI*(i*2+0.5*(j-1.5))/8;
                    double r=(j==0||j==3)?7.6:10;
                    float sx=12+(float)(Math.cos(a)*r),sy=12+(float)(Math.sin(a)*r);
                    if(i==0&&j==0)path.moveTo(sx,sy);else path.lineTo(sx,sy);
                }
                path.close();p.setStrokeWidth(1.65f);c.drawPath(path,p);break;
            case "prefs":
                line(3,6,21,6);line(3,12,21,12);line(3,18,21,18);
                p.setStrokeWidth(4);line(8,5,8,7);line(16,11,16,13);line(11,17,11,19);break;
            case "theme":
                path.rewind();path.moveTo(13,21);path.cubicTo(-1,22,-1,-0.5f,14,2.7f);
                path.cubicTo(23,4,24,16,16.5f,15);path.cubicTo(11.5f,14,18,21,13,21);c.drawPath(path,p);
                mark(7,11.5f,1.25f);mark(10,7.4f,1.25f);mark(15.7f,8.2f,1.25f);break;
            case "hand":
                box(3,5,14,19,2);line(21,7,21,17);poly(18,10,16,12,18,14);break;
            case "edit":case "select":
                poly(8,3,12,5,16,3);line(12,5,12,19);poly(8,21,12,19,16,21);
                poly(6,9,3,12,6,15);poly(18,9,21,12,18,15);break;
            case "selectAll":box(6,7,18,17,1);poly(3,8,3,4,7,4);poly(17,4,21,4,21,8);
                poly(3,16,3,20,7,20);poly(17,20,21,20,21,16);break;
            case "keyboard":
                box(1.5f,4.5f,22.5f,19.5f,2.4f);
                for(int i=0;i<4;i++){mark(6+4*i,8.6f,.9f);mark(6+4*i,12,.9f);}
                line(8,15.7f,16,15.7f);break;
            case "undo":case "redo":case "reply":
                if(icon.equals("redo"))c.scale(-1,1,12,12);
                poly(9,3.5f,3,9.5f,9,15.5f);line(3,9.5f,13,9.5f);
                arc(4.5f,9.5f,21,26,-90,90);line(21,18,21,20);break;
            case "private":case "privacy":
                path.rewind();path.moveTo(12,2);path.lineTo(20,5);path.lineTo(20,12);path.quadTo(20,18,12,22);
                path.quadTo(4,18,4,12);path.lineTo(4,5);path.close();c.drawPath(path,p);
                poly(8.5f,11.5f,11,14.2f,15.6f,9.4f);break;
            case "clock":circle(12,12,9);poly(12,6,12,12,16,14);break;
            case "height":box(3,6,21,18,1.6f);line(3,2,21,2);line(3,22,21,22);line(9,14,15,14);break;
            case "number":line(10,3,7,21);line(17,3,14,21);line(4,9,21,9);line(3,15,20,15);break;
            case "dictionary":case "book":
                box(4,3,20,21,2);line(4,16.6f,20,16.6f);line(8,8,15,8);line(8,11.5f,12,11.5f);break;
            case "person":circle(12,7.3f,4);arc(4,14,20,27,180,180);break;
            case "checkText":poly(2,17,8,3,14,17);line(4,12,12,12);poly(12.5f,18,15.5f,21,22,14.5f);break;
            case "swipe":case "gesture":
                path.rewind();path.moveTo(3,17);path.cubicTo(11,17,3,3,11,6);path.cubicTo(17,9,9,19,16.5f,16);
                path.quadTo(20,14,21,7);c.drawPath(path,p);mark(21,7,2.4f);break;
            case "info":circle(12,12,9.4f);mark(12,7.3f,1.2f);line(12,11,12,17);break;
            case "more":mark(5,12,1.8f);mark(12,12,1.8f);mark(19,12,1.8f);break;
            case "star":
                path.rewind();
                for(int i=0;i<10;i++){
                    double a=Math.PI*(i/5.0-0.5),r=(i%2==0?10:5);
                    float u=12+(float)(r*Math.cos(a)),v=12+(float)(r*Math.sin(a));
                    if(i==0)path.moveTo(u,v);else path.lineTo(u,v);
                }
                path.close();c.drawPath(path,p);break;
            case "enterTab":line(19,6,19,18);poly(10,6,16,12,10,18);line(3,12,16,12);break;
            case "start":case "end":
                if(icon.equals("start"))c.rotate(180,12,12);
                line(19,4,19,20);poly(9,5,16,12,9,19);line(2,12,16,12);break;
            case "space":poly(3,10,3,15,21,15,21,10);break;
            case "pen":
                outline(3,21,4,15,16,3,21,8,9,20,3,21);line(13,6,18,11);break;
            default:break;
        }
        c.restoreToCount(save);c=null;
    }
}
