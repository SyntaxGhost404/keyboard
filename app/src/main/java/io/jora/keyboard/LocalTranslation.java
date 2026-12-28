package io.jora.keyboard;

import android.annotation.TargetApi;
import android.content.Context;
import android.icu.util.ULocale;
import android.os.*;
import android.view.translation.*;
import java.util.Collections;
import java.util.function.Consumer;

/** An explicitly requested draft. No editor or clipboard text is sent automatically. */
final class LocalTranslation {
    private final Context context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private Consumer<String> listener;
    private Runnable dispose;
    private int version;
    private final Runnable timeout=()->complete(version,null);

    LocalTranslation(Context context){this.context=context;}
    void cancel(){
        version++;
        main.removeCallbacks(timeout);listener=null;
        if(dispose!=null){
            Runnable release=dispose;dispose=null;
            try{release.run();}catch(RuntimeException ignored){}
        }
    }
    private void complete(int id,String value){
        if(id!=version||listener==null)return;
        Consumer<String> result=listener;cancel();result.accept(value);
    }
    void request(String text,boolean fromBangla,Consumer<String> result){
        cancel();listener=result;int id=version;
        if(Build.VERSION.SDK_INT<31){complete(id,null);return;}
        main.postDelayed(timeout,4500);
        try{OnDevice.request(this,id,text,fromBangla);}
        catch(RuntimeException e){complete(id,null);}
    }
    @TargetApi(31)
    private static final class OnDevice {
        static void request(LocalTranslation job,int id,String text,boolean bn){
            TranslationManager manager=job.context.getSystemService(TranslationManager.class);
            if(manager==null){job.complete(id,null);return;}
            TranslationSpec english=new TranslationSpec(ULocale.UK,TranslationSpec.DATA_FORMAT_TEXT);
            TranslationSpec bangla=new TranslationSpec(ULocale.forLanguageTag("bn-BD"),TranslationSpec.DATA_FORMAT_TEXT);
            TranslationContext pair=new TranslationContext.Builder(bn?bangla:english,bn?english:bangla).build();
            manager.createOnDeviceTranslator(pair,job.main::post,translator->{
                if(translator==null){job.complete(id,null);return;}
                if(id!=job.version){translator.destroy();return;}
                CancellationSignal signal=new CancellationSignal();
                job.dispose=()->{signal.cancel();translator.destroy();};
                try{
                    TranslationRequest request=new TranslationRequest.Builder()
                            .setTranslationRequestValues(Collections.singletonList(TranslationRequestValue.forText(text))).build();
                    translator.translate(request,signal,job.main::post,response->{
                        if(job.version!=id)return;
                        TranslationResponseValue value=response==null||response.getTranslationStatus()!=TranslationResponse.TRANSLATION_STATUS_SUCCESS
                                ?null:response.getTranslationResponseValues().get(0);
                        CharSequence out=value!=null&&value.getStatusCode()==TranslationResponseValue.STATUS_SUCCESS?value.getText():null;
                        job.complete(id,out==null||out.toString().trim().isEmpty()?null:out.toString());
                    });
                }catch(RuntimeException e){job.complete(id,null);}
            });
        }
    }
}
