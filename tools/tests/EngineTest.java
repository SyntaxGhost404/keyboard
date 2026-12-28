package io.jora.keyboard;

import java.nio.*;
import java.nio.file.*;
import java.util.*;

public class EngineTest {
    static int tests;
    static void check(boolean passed,Object msg){
        if(!passed)throw new AssertionError(msg);
        tests++;
    }
    static void eq(Object observed,Object expected){
        check(Objects.equals(observed,expected),observed+" != "+expected);
    }
    static ByteBuffer load(String name)throws Exception {
        return ByteBuffer.wrap(Files.readAllBytes(Paths.get("app/src/main/assets/"+name)));
    }
    static Suggest.Result find(Suggest engine,String w) {
        return engine.lookup(w,new String[0],Collections.emptyList(),Collections.emptyList(),false,false,()->false);
    }
    public static void main(String[] args)throws Exception{
        Lexicon uk=new Lexicon(load("en.lex"),false),bn=new Lexicon(load("bn.lex"),true);
        BanglaContext ctx=new BanglaContext(load("bn.ctx"),bn);
        Suggest u=new Suggest(uk,null),b=new Suggest(bn,ctx);
        for(String word:new String[]{"centre","licence","favourite","programme","theatre","analyse","organise","colour","judgement","license","Thanks"})
            check(uk.has(word),word);
        for(String word:new String[]{"আমি","ভালো","ঢাকায়","ঢাকায়","বইগুলোতে","বাংলাদেশ","কি","কী","শিক্ষা","আছো","আছেন","তুমি"})
            check(bn.has(word),word);
        for(String[] t:new String[][]{{"আমি ভালো","আছি"},{"আপনি কেমন","আছেন"},{"তুমি কেমন","আছো"},{"আমার মনে","হয়"},{"আমি জানি","না"}}){
            List<String> words=ctx.next(Writing.split(t[0]),5);
            System.out.println(t[0]+" → "+words);
            eq(words.get(0),t[1]);
        }
        eq(find(u,"teh").correction,"the");
        eq(find(u,"recieve").correction,"receive");
        eq(find(u,"iPhone").correction,null);
        eq(find(u,"colour").correction,null);
        eq(find(b,"বাংলাদশ").correction,"বাংলাদেশ");
        eq(find(b,"কী").correction,null);
        eq(find(b,"বইগুলোতে").correction,null);
        check(find(u,"tomor").words.contains("tomorrow"),find(u,"tomor").words);
        check(find(b,"বাংলা").words.contains("বাংলাদেশ"),find(b,"বাংলা").words);
        eq(Writing.key("ঢাকায়"),Writing.key("ঢাকায়"));
        eq(Writing.dependent("ই","ক"),"ি");
        eq(Writing.dependent("আ",""),"আ");
        eq(Writing.dependent("উ","শ্"),"উ");
        eq(Writing.deleteUnits("a👨‍👩‍👧‍👦"),"👨‍👩‍👧‍👦".length());
        eq(Writing.deleteUnits("Hi 🇧🇩"),4);
        eq(Writing.deleteUnits("a👍🏽"),4);
        eq(Writing.deleteUnits("বড়"),2);
        eq(Writing.deleteUnits("বই"),1);
        eq(Writing.capStart("Dr. "),false);
        eq(Writing.capStart("See you. "),true);
        eq(Writing.capStart("ধন্যবাদ। "),true);
        eq(Writing.history("What happened? I am going "),"I am going");
        eq(Writing.previousWordUnits("one two " ),4);
        eq(u.spelling("coluor",4,()->false).get(0),"colour");
        eq(b.spelling("বাংলাদশ",5,()->false).get(0),"বাংলাদেশ");
        for(String[] t:new String[][]{{"She go to school.","She goes to school."},{"They is here.","They are here."},
                {"The books is on the table.","The books are on the table."},{"I have a apple.","I have an apple."},
                {"We did not went.","We did not go."},{"I has a question.","I have a question."},
                {"আমরা কাল যাবেন।","আমরা কাল যাব।"},{"তুমি কেমন আছেন?","তুমি কেমন আছ?"},
                {"সে কী করছো?","সে কী করছে?"},{"আপনি কেমন আছো?","আপনি কেমন আছেন?"},
                {"আমি কাল স্কুলে যাবেন।","আমি কাল স্কুলে যাব।"}}){
            Grammar.Edit e=Grammar.inspect(t[0],Writing.bangla(t[0]));
            check(e!=null,t[0]);eq(e.apply(t[0]),t[1]);
        }
        for(String t:new String[]{"আমি ভালো আছি।","তুমি কেমন আছো?","আপনি কেমন আছেন?",
                "The team are playing well.","My driving licence.","She goes to school."})
            eq(Grammar.inspect(t,Writing.bangla(t)),null);
        for(String w:new String[]{"hello","world","colour","tomorrow","thanks","friend","morning","keyboard",
                "বাংলা","আমি","তুমি","ঢাকা","ভালো","দেশ","কেমন","আছেন","বাংলাদেশ"}){
            Glide.Trace t=new Glide.Trace();
            for(char c:Writing.key(w).toCharArray()){
                c=Glide.mapped(c);
                if(Keys.x(c)>=0)t.point(Keys.x(c),Keys.y(c));
            }
            List<String> hits=Glide.decode(t,Writing.bangla(w)?b:u,Collections.emptyList(),()->false);
            check(hits.contains(w),w+" absent in "+hits);
            System.out.println("Glide: "+w+" → "+hits);
        }
        System.out.println("Passed "+tests+" assertions");
    }
}
