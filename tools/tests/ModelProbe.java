package io.jora.keyboard;

import android.app.*;
import android.os.Bundle;
import android.util.Log;
import java.util.*;

/** Test-only instrumentation. Runs the installed JNI runtime and all four graphs on synthetic text. */
public final class ModelProbe extends Instrumentation {
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart() {
        Bundle results=new Bundle();
        int status=Activity.RESULT_CANCELED;
        try {
            Packs packs=Packs.get(getTargetContext());
            try(Packs.Session s=new Packs.Session(packs);
                Packs.Proofreader g=new Packs.Proofreader(packs)){
                for(String input:new String[]{"আমি ভালো","আপনি কেমন","Thank","How are","I am going","Good","Thank"}){
                    List<String> response=s.next(input,Writing.bangla(input),()->false);
                    if(response.isEmpty())throw new AssertionError("No next-word predictions");
                    String top=response.subList(0,Math.min(response.size(),5)).toString();
                    results.putString(input,top);Log.i("JoraProbe",input+" -> "+top);
                }
                results.putBoolean("prediction_graph",s.ready());
                if(!s.ready())throw new AssertionError("Prediction runtime did not start");
                for(String sentence:new String[]{"She go to school.","This are a test.","They is here.","I like tea."}){
                    String edit=g.generate(sentence,()->false);
                    results.putString(sentence,edit);Log.i("JoraProbe",sentence+" -> "+edit);
                    if(!g.ready())throw new AssertionError("Grammar runtime did not start");
                }
                results.putBoolean("grammar_graphs",g.ready());
                status=Activity.RESULT_OK;
            }
        }catch(Throwable t){
            results.putString("failure",t.toString());Log.e("JoraProbe","Failed",t);
        }
        finish(status,results);
    }
}
