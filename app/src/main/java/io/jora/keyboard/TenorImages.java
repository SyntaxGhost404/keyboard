package io.jora.keyboard;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import java.io.*;
import java.nio.ByteBuffer;

/** Preserve animation and transparency when possible, matching the MIME types of the active editor. */
final class TenorImages {
    static final String GIF="image/gif",WEBP="image/webp",PNG="image/png";
    static boolean accepts(String[] types,String mime){
        if(types!=null)for(String type:types)
            if(type!=null&&ClipDescription.compareMimeTypes(mime,type))return true;
        return false;
    }
    static String format(boolean sticker,String[] types){
        // The publisher's sticker WebP is animated and has a smooth alpha channel.
        if(sticker&&accepts(types,WEBP))return WEBP;
        if(accepts(types,GIF))return GIF;
        if(sticker&&accepts(types,PNG))return PNG;
        return "";
    }
    static final class Attachment{
        final Uri uri;
        final String mime;
        Attachment(Uri uri,String type){this.uri=uri;mime=type;}
    }
    static Attachment prepare(Context app,TenorClient client,TenorPage.Result item,String[] types)throws IOException{
        String target=format(item.sticker,types);
        byte[] data;
        switch(target){
            case WEBP:
                data=client.preview(item);
                if(!target.equals(TenorClient.mime(data))&&accepts(types,GIF)){
                    target=GIF;data=client.fullGif(item);
                }
                break;
            case GIF:
                try{data=client.fullGif(item);}
                catch(IOException unavailable){
                    if(Thread.currentThread().isInterrupted())throw unavailable;
                    data=client.preview(item);
                }
                break;
            case PNG:
                data=png(Build.VERSION.SDK_INT>=28?client.preview(item):client.fullGif(item));break;
            default:throw new IOException("App accepts links only");
        }
        if(!target.equals(TenorClient.mime(data)))throw new IOException("This format is unavailable");
        bounds(data);
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
        return new Attachment(TenorProvider.stage(app,data),target);
    }
    private static void dimensions(int width,int height)throws IOException{
        if(width<1||height<1||width>3072||height>3072||(long)width*height>4_194_304)
            throw new IOException("Unsupported image dimensions");
    }
    private static BitmapFactory.Options bounds(byte[] bytes)throws IOException{
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
        dimensions(o.outWidth,o.outHeight);return o;
    }
    private static byte[] png(byte[] input)throws IOException{
        bounds(input);
        Bitmap image=Build.VERSION.SDK_INT>=28?Modern.first(input):BitmapFactory.decodeByteArray(input,0,input.length);
        if(image==null)throw new IOException("Unreadable sticker");
        try{
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            if(!image.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("Cannot encode sticker");
            return out.toByteArray();
        }finally{image.recycle();}
    }
    static Drawable preview(Context ctx,byte[] data,int maxEdge)throws IOException{
        if(TenorClient.mime(data)==null)throw new IOException("Not an image");
        if(Build.VERSION.SDK_INT>=28)return Modern.decode(data,maxEdge);
        BitmapFactory.Options info=bounds(data);
        if(GIF.equals(TenorClient.mime(data))&&info.outWidth*info.outHeight<=640*640){
            Movie movie=Movie.decodeByteArray(data,0,data.length);
            if(movie!=null&&movie.duration()>0)return new Frames(movie);
        }
        BitmapFactory.Options o=new BitmapFactory.Options();
        o.inSampleSize=Math.max(1,Math.max(info.outHeight,info.outWidth)/maxEdge);
        Bitmap b=BitmapFactory.decodeByteArray(data,0,data.length,o);
        if(b==null)throw new IOException("No preview for this device");
        return new BitmapDrawable(ctx.getResources(),b);
    }
    private static final class Modern {
        static Bitmap first(byte[] bytes)throws IOException{
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes)),
                    (d,i,s)->d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE));
        }
        static Drawable decode(byte[] data,int edge)throws IOException{
            return ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(data)),(d,info,src)->{
                int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                if(w<1||h<1||w>3072||h>3072||(long)w*h>4_194_304)throw new IllegalArgumentException("Image too large");
                float scale=Math.min(1,edge/(float)Math.max(w,h));
                d.setTargetSize(Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)));
                d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        }
    }
    /** Animated GIF fallback for Android 8 and 8.1. */
    private static final class Frames extends Drawable implements Animatable,Runnable {
        final Movie movie;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private long since;
        private boolean active;
        Frames(Movie m){movie=m;}
        @Override public int getIntrinsicWidth(){return movie.width();}
        @Override public int getIntrinsicHeight(){return movie.height();}
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
        @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        @Override public void draw(Canvas c){
            Rect r=getBounds();int save=c.save();
            c.translate(r.left,r.top);c.scale(r.width()/(float)movie.width(),r.height()/(float)movie.height());
            movie.setTime((int)((SystemClock.uptimeMillis()-since)%movie.duration()));movie.draw(c,0,0,paint);
            c.restoreToCount(save);
            if(active)scheduleSelf(this,SystemClock.uptimeMillis()+42);
        }
        @Override public void start(){if(!active){since=SystemClock.uptimeMillis();active=true;invalidateSelf();}}
        @Override public void stop(){active=false;unscheduleSelf(this);}
        @Override public boolean isRunning(){return active;}
        @Override public void run(){if(active)invalidateSelf();}
    }
}
