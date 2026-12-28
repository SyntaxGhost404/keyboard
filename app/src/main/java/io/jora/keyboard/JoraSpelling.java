package io.jora.keyboard;

import android.os.Build;
import android.service.textservice.SpellCheckerService;
import android.view.textservice.*;
import java.util.*;
import java.util.regex.*;

/** Android's optional system text service. Each token chooses its own script. */
public final class JoraSpelling extends SpellCheckerService {
    private static final Pattern WORD=Pattern.compile("[\\p{L}][\\p{L}\\p{M}\\u200d\\u200c]*(?:[’'-][\\p{L}\\p{M}]+)*");
    private static SuggestionsInfo answer(TextInfo q,int flags,List<String> result){
        return new SuggestionsInfo(flags,result.toArray(new String[0]),q.getCookie(),q.getSequence());
    }
    @Override public Session createSession(){
        return new Session(){
            private Config options;
            private Personal personal;
            private Packs packs;

            @Override public void onCreate(){
                options=new Config(JoraSpelling.this);
                personal=new Personal(options);
            }
            private SuggestionsInfo inspect(TextInfo info,String raw,int limit) {
                if(!options.yes("spell")||!Writing.simpleWord(raw)||raw.length()<2||raw.length()>32
                        ||options.yes("incognito"))return answer(info,0,Collections.emptyList());
                if(packs==null)packs=Packs.get(JoraSpelling.this);
                Suggest engine=packs.engine(Writing.bangla(raw));
                String key=Writing.key(raw);
                if(personal.protects(raw)||Writing.mixedCase(raw)||(engine.lex.has(raw)&&!Suggest.knownTypo(raw)
                        &&!"color".equals(key)&&!"favorite".equals(key)))
                    return answer(info,SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY,Collections.emptyList());
                List<String> fixes=engine.spelling(raw,Math.min(8,limit),()->Thread.currentThread().isInterrupted());
                return answer(info,SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO,fixes);
            }
            @Override public SuggestionsInfo onGetSuggestions(TextInfo q,int limit) {
                return inspect(q,q.getText(),limit);
            }
            @Override public SentenceSuggestionsInfo[] onGetSentenceSuggestionsMultiple(TextInfo[] qs,int limit){
                if(qs==null)return new SentenceSuggestionsInfo[0];
                SentenceSuggestionsInfo[] result=new SentenceSuggestionsInfo[qs.length];
                for(int i=0;i<qs.length;i++){
                    TextInfo q=qs[i];
                    String text=q.getText();
                    if(text.length()>2048)text=text.substring(0,2048);
                    ArrayList<SuggestionsInfo> replies=new ArrayList<>();
                    ArrayList<Integer> offsets=new ArrayList<>(),lengths=new ArrayList<>();
                    Matcher m=WORD.matcher(text);
                    Grammar.Edit edit=options.yes("grammar")&&!options.yes("incognito")?
                            Grammar.inspect(text,Writing.bangla(text)):null;
                    while(m.find()&&replies.size()<100){
                        if(edit!=null && m.start()<edit.end && m.end()>edit.start){
                            if(m.start()<=edit.start){
                                int flag=Build.VERSION.SDK_INT>=31?SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_GRAMMAR_ERROR:
                                        SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO;
                                replies.add(answer(q,flag,Collections.singletonList(edit.replacement)));
                                offsets.add(edit.start);lengths.add(edit.end-edit.start);
                            }
                        }else{
                            boolean technical=(m.start()>0&&"@/#:._".indexOf(text.charAt(m.start()-1))!=-1)
                                    ||(m.end()<text.length()&&"@/_".indexOf(text.charAt(m.end()))!=-1);
                            replies.add(technical?answer(q,0,Collections.emptyList()):inspect(q,m.group(),limit));
                            offsets.add(m.start());lengths.add(m.end()-m.start());
                        }
                    }
                    int[] starts=new int[replies.size()],spans=new int[replies.size()];
                    for(int j=0;j<starts.length;j++){starts[j]=offsets.get(j);spans[j]=lengths.get(j);}
                    result[i]=new SentenceSuggestionsInfo(replies.toArray(new SuggestionsInfo[0]),starts,spans);
                }
                return result;
            }
        };
    }
}
