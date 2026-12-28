package io.jora.keyboard;

import android.content.*;
import android.os.*;
import android.speech.*;
import java.util.*;

/** User initiated, foreground only. Text is committed once, after a final result. */
final class Voice implements RecognitionListener {
    interface Sink { void state(String message); void finish(String text,String error); }
    private final Sink sink;
    private final Context context;
    private SpeechRecognizer recognizer;
    private boolean listening;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable timeout=()->end("","Voice typing timed out");
    Voice(Context c,Sink events){context=c;sink=events;}
    void start(boolean bd,boolean offlineOnly){
        cancel();
        boolean local=Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(context);
        if(!local&&(offlineOnly||!SpeechRecognizer.isRecognitionAvailable(context))){
            sink.finish("",offlineOnly?"No on-device speech service":"No Android speech service");return;
        }
        try{
            recognizer=local?SpeechRecognizer.createOnDeviceSpeechRecognizer(context):SpeechRecognizer.createSpeechRecognizer(context);
            recognizer.setRecognitionListener(this);
            Intent req=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE,bd?"bn-BD":"en-GB")
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3);
            listening=true;sink.state(bd?"বলুন…":"Listening…");
            main.postDelayed(timeout,60000);recognizer.startListening(req);
        }catch(RuntimeException ex){end("","Cannot start voice typing");}
    }
    void cancel(){
        listening=false;main.removeCallbacks(timeout);
        if(recognizer!=null){
            try{recognizer.cancel();recognizer.destroy();}catch(RuntimeException ignored){}
            recognizer=null;
        }
    }
    private void end(String text,String error){cancel();sink.finish(text,error);}
    private static String best(Bundle data){
        List<String> r=data==null?null:data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return r==null||r.isEmpty()?"":r.get(0);
    }
    @Override public void onReadyForSpeech(Bundle p){}
    @Override public void onBeginningOfSpeech(){}
    @Override public void onRmsChanged(float v){}
    @Override public void onBufferReceived(byte[] bytes){}
    @Override public void onEndOfSpeech(){if(listening)sink.state("Finishing…");}
    @Override public void onError(int e){
        if(!listening)return;
        String message;
        switch(e){
            case SpeechRecognizer.ERROR_NO_MATCH:case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:message="No speech recognised";break;
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:message="Microphone permission needed";break;
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                message="Speech language unavailable";break;
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:message="Microphone is busy";break;
            default:message="Android speech service unavailable";
        }
        end("",message);
    }
    @Override public void onResults(Bundle r){
        if(listening){String text=best(r);end(text,text.isEmpty()?"No speech recognised":"");}
    }
    @Override public void onPartialResults(Bundle r){String s=best(r);if(listening&&!s.isEmpty())sink.state(s);}
    @Override public void onEvent(int code,Bundle opts){}
}
