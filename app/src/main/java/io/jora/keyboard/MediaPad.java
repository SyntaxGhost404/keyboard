package io.jora.keyboard;

import android.content.Context;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;

/** Local receiver on the typing pad. Demonstrates the same commitContent contract as chat apps. */
final class MediaPad extends EditText {
    private final ImageView preview;
    private int revision;
    MediaPad(Context context){
        super(context);preview=new ImageView(context);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setVisibility(GONE);
        preview.setOnClickListener(v->clearMedia());
        preview.setAdjustViewBounds(true);
        if(android.os.Build.VERSION.SDK_INT<28)preview.setLayerType(View.LAYER_TYPE_SOFTWARE,null);
    }
    ImageView preview(){return preview;}
    void clearMedia(){
        revision++;
        Drawable old=preview.getDrawable();if(old instanceof Animatable)((Animatable)old).stop();
        preview.setImageDrawable(null);preview.setVisibility(GONE);
    }
    @Override protected void onDetachedFromWindow(){clearMedia();super.onDetachedFromWindow();}
    @Override public InputConnection onCreateInputConnection(EditorInfo info){
        InputConnection base=super.onCreateInputConnection(info);if(base==null)return null;
        info.contentMimeTypes=android.os.Build.VERSION.SDK_INT>=28?
                new String[]{"image/gif","image/webp","image/png"}:new String[]{"image/gif","image/png"};
        return new InputConnectionWrapper(base,false){
            @Override public boolean commitContent(InputContentInfo data,int flags,Bundle opts){
                if(data==null||!"io.jora.keyboard.tenor".equals(data.getContentUri().getAuthority())||
                        !"content".equals(data.getContentUri().getScheme())||!isAttachedToWindow())return false;
                // This pad and Jora's provider share a UID. Neither needs persistent URI permissions.
                int token=++revision;
                new Thread(()->read(data,token),"Jora-pad").start();
                return true;
            }
        };
    }
    private void read(InputContentInfo data,int token){
        try(InputStream in=getContext().getContentResolver().openInputStream(data.getContentUri())){
            if(in==null)throw new FileNotFoundException();
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[16384];int n;
            while((n=in.read(buffer))>=0){
                if(n+out.size()>TenorClient.FULL)throw new IOException("Large attachment");
                out.write(buffer,0,n);
            }
            Drawable media=TenorImages.preview(getContext(),out.toByteArray(),512);
            String description=String.valueOf(data.getDescription().getLabel());
            post(()->{
                if(token!=revision||!isAttachedToWindow())return;
                clearMedia();
                preview.setImageDrawable(media);preview.setVisibility(VISIBLE);
                preview.setContentDescription(description+". Tap to remove");
                if(media instanceof Animatable)((Animatable)media).start();
                preview.requestLayout();
            });
        }catch(IOException|RuntimeException error){
            post(()->{if(token==revision&&isAttachedToWindow())
                Toast.makeText(getContext(),"Unable to show this file",Toast.LENGTH_SHORT).show();});
        }
    }
}
