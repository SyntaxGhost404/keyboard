package io.jora.keyboard;

import java.util.*;
import java.util.function.BooleanSupplier;

/** Scoring a possible word and deciding to overwrite a typed word are separate decisions. */
final class Suggest {
    final Lexicon lex;
    final BanglaContext context;
    private static final Map<String,String> FIXES=new HashMap<>();
    private static void fixes(String ... words){
        for(int i=0;i<words.length;i+=2)FIXES.put(Writing.key(words[i]),words[i+1]);
    }
    static {
        fixes("teh","the","hte","the","thw","the","adn","and","nad","and","taht","that",
            "thta","that","thier","their","tehy","they","woudl","would","shoudl","should",
            "coudl","could","youre","you're","youve","you've","youll","you'll",
            "dont","don't","doesnt","doesn't","didnt","didn't","isnt","isn't","wasnt","wasn't",
            "werent","weren't","wouldnt","wouldn't","shouldnt","shouldn't","couldnt","couldn't",
            "havent","haven't","hasnt","hasn't","hadnt","hadn't","arent","aren't","whats","what's",
            "thats","that's","theres","there's","wont","won't","cant","can't","im","I'm","ive","I've",
            "becuase","because","becasue","because","beacuse","because","alot","a lot",
            "recieve","receive","recieved","received","definately","definitely","definatly","definitely",
            "sepperate","separate","seperate","separate","goverment","government","tomorow","tomorrow",
            "tommorow","tomorrow","tommorrow","tomorrow","wierd","weird","freind","friend",
            "beleive","believe","accomodate","accommodate","adress","address","untill","until",
            "colur","colour","coluor","colour","favouirte","favourite","favourtie","favourite",
            "keybaord","keyboard","mesage","message","langauge","language","hwo","how","helo","hello",
            "helllo","hello","tge","the","tghe","the","quikc","quick","wrold","world","wrld","world",
            "thansk","thanks","plese","please","cofee","coffee","beter","better","applciation","application",
            "বাংলাদশ","বাংলাদেশ","বংলাদেশ","বাংলাদেশ","বাংলাদেস","বাংলাদেশ","বাংলদেছ","বাংলাদেশ",
            "বংলা","বাংলা","ধন্যবাদদ","ধন্যবাদ","ধনবাদ","ধন্যবাদ","ধন্যবাধ","ধন্যবাদ",
            "আমমি","আমি","কমেন","কেমন","তুমমি","তুমি","অভিগ্গতা","অভিজ্ঞতা",
            "স্বাধিনতা","স্বাধীনতা","বাংলদশ","বাংলাদেশ","আামি","আমি","বরতমানে","বর্তমানে",
            "ভলবাসি","ভালোবাসি","বিশ্ববিদ্যলয়","বিশ্ববিদ্যালয়","পরিক্ষা","পরীক্ষা","দায়ীত্ব","দায়িত্ব",
            "প্রয়জন","প্রয়োজন","পরিস্কার","পরিষ্কার","বিস্তারিতত","বিস্তারিত");
    }
    static final class Result {
        final List<String> words;
        final String correction;
        final boolean misspelled;
        Result(List<String> w,String a,boolean m){words=w;correction=a;misspelled=m;}
    }
    static final class Pick {
        final String text;
        final int score;
        Pick(String word,int value){text=word;score=value;}
    }
    static final class Ranked {
        final Map<String,Pick> map=new HashMap<>();
        void add(String text,int score){
            if(text==null||text.isEmpty())return;
            String k=Writing.key(text);
            Pick p=map.get(k);
            if(p==null||score<p.score)map.put(k,new Pick(text,score));
        }
        List<Pick> list(){
            List<Pick> result=new ArrayList<>(map.values());
            result.sort((a,b)->a.score!=b.score?Integer.compare(a.score,b.score):a.text.compareTo(b.text));
            return result;
        }
    }
    Suggest(Lexicon l,BanglaContext model){lex=l;context=model;}
    static boolean alwaysPreserve(String s){
        return !Writing.simpleWord(s)||Writing.mixedCase(s)||s.length()<2 || s.endsWith("-")||s.endsWith("'")||
                s.endsWith("’")||s.endsWith("্")||s.indexOf('\u200d')>=0||s.indexOf('\u200c')>=0;
    }
    static boolean knownTypo(String raw){return FIXES.containsKey(Writing.key(raw));}
    static String safeFix(String raw){
        String key=Writing.key(raw);
        String value=FIXES.get(key);
        return value==null||alwaysPreserve(raw)?null:Writing.restoreCase(value,raw);
    }

    Result lookup(String typed,String[] past,List<String> predicted,List<String> personal,
                  boolean protectedWord,boolean finish,BooleanSupplier cancel) {
        final String key=Writing.key(typed);
        final int length=key.length();
        final int[] path=context==null?null:context.history(past);
        final int found=lex.find(key);
        final boolean typo=knownTypo(typed);
        final boolean legitimate=protectedWord||found>=0&&!typo;
        final boolean safe=!protectedWord&&!alwaysPreserve(typed);
        Ranked options=new Ranked();
        Ranked repairs=new Ranked();
        if(!finish){
            int bias=0;
            for(String s:personal) {
                if(!Writing.key(s).equals(key))options.add(s,-120+bias++);
            }
            for(int i=0;i<predicted.size();i++) {
                String next=predicted.get(i);
                if(Writing.key(next).startsWith(key) && !Writing.key(next).equals(key))
                    options.add(Writing.restoreCase(next,typed),35+i*5);
            }
        }
        String strong=safe?safeFix(typed):null;
        if(strong!=null) {
            options.add(strong,-180);
            if(finish)return new Result(Collections.singletonList(strong),strong,true);
        }
        if(length==0||length>32||cancel.getAsBoolean())return new Result(Collections.emptyList(),null,false);
        if(!finish){
            lex.complete(key,26,(id,extra)->{
                int cost=lex.cost(id);
                if(context!=null)cost=(cost+2*context.cost(path,id))/3;
                String w=lex.form(id);
                options.add(Writing.restoreCase(w,typed),cost+extra);
            });
        }
        boolean uncertain=!legitimate&&safe&&length>=2;
        if(uncertain || !finish&&length>=3&&options.map.size()<4){
            int limit=length<3?8:length<5?11:length<7?15:20;
            if(legitimate || finish)limit=Math.min(limit,11);
            lex.nearby(key,limit,(id,edits)->{
                int cost=lex.cost(id);
                if(cost>=248 && edits>8)return;
                String candidate=lex.form(id);
                String norm=Writing.key(candidate);
                if(norm.equals(key))return;
                int lexical=context==null?cost:(cost+context.cost(path,id)*2)/3;
                int price=lexical+edits*9+(key.charAt(0)==norm.charAt(0)?0:19);
                int next=predicted.indexOf(candidate);
                if(next>=0)price-=Math.max(5,40-next*3);
                if(!lex.bn&&Character.isUpperCase(candidate.charAt(0))&&!Character.isUpperCase(typed.charAt(0)))
                    price+=20;
                String text=Writing.restoreCase(candidate,typed);
                repairs.add(text,price);
                options.add(text,price+(legitimate?60:-36));
            },cancel);
        }
        if(strong==null && uncertain && length>=(lex.bn?5:4)){
            List<Pick> sorted=repairs.list();
            if(!sorted.isEmpty()){
                Pick first=sorted.get(0);
                int margin=sorted.size()==1?100:sorted.get(1).score-first.score;
                String guess=Writing.key(first.text);
                boolean close=guess.charAt(0)==key.charAt(0) && Math.abs(length-guess.length())<=1;
                boolean prefix=guess.startsWith(key) || key.startsWith(guess);
                boolean rareName=Character.isUpperCase(typed.charAt(0))&&past.length>0;
                if(!prefix && close&&!rareName&&first.score<=(lex.bn?159:181)&&margin>=(lex.bn?21:15))
                    strong=first.text;
            }
        }
        ArrayList<String> result=new ArrayList<>();
        if(strong!=null)result.add(strong);
        for(Pick p:options.list()){
            if(!result.contains(p.text))result.add(p.text);
            if(result.size()==8)break;
        }
        return new Result(result,strong,!legitimate&&length>1&&Writing.simpleWord(typed));
    }
    /** Only plausible spelling alternatives. Never return longer completions as spelling fixes. */
    List<String> spelling(String typed,int count,BooleanSupplier cancel) {
        if(count<=0)return Collections.emptyList();
        String key=Writing.key(typed);
        Ranked r=new Ranked();
        r.add(safeFix(typed),-250);
        if(key.equals("color"))r.add(Writing.restoreCase("colour",typed),-200);
        if(key.equals("favorite"))r.add(Writing.restoreCase("favourite",typed),-200);
        lex.nearby(key,key.length()<5?11:20,(id,edit)->{
            String guess=lex.form(id);
            int bonus=guess.charAt(0)==key.charAt(0)?0:18;
            r.add(Writing.restoreCase(guess,typed),lex.cost(id)+edit*10+bonus);
        },cancel);
        ArrayList<String> result=new ArrayList<>();
        for(Pick p:r.list()){
            if(!Writing.key(p.text).equals(key))result.add(p.text);
            if(result.size()==count)break;
        }
        return result;
    }
}
