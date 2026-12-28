package io.jora.keyboard;

import java.util.*;
import java.util.regex.*;

/** Conservative, review-only edits. The same offsets work for Android sentence suggestions. */
final class Grammar {
    static final class Edit {
        final int start,end;
        final String replacement,reason;
        Edit(int from,int to,String text,String why) {
            start=from;end=to;replacement=text;reason=why;
        }
        String apply(String original){
            return original.substring(0,start)+replacement+original.substring(end);
        }
        String before(String original){return original.substring(start,end);}
    }
    private static final List<Rule> EN=new ArrayList<>(),BD=new ArrayList<>();
    private static final int CI=Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE;
    private static final String BOUND="(?:^|[\\s,;])";
    private static final String STOP="(?=$|[\\s.,!?।;:])";
    private static final Pattern DUP=Pattern.compile("(?<![\\p{L}\\p{M}])([\\p{L}\\p{M}]{2,})[ \\t]+\\1"+STOP,CI);
    private static final Pattern PRONOUN=Pattern.compile("(?:^|[.!?।]\\s*)(আমি|আমরা|তুমি|তোমরা|আপনি|আপনারা|সে|তারা|তিনি|তাঁরা)\\s+");
    private static final Pattern VERB=Pattern.compile("([\\p{L}\\p{M}]+)(?=\\s*(?:না|কি|তো)?[।?!.,]*$)");
    private static final Map<String,String[]> AGREEMENT=new HashMap<>();
    private static class Rule {
        final Pattern pattern;
        final String replacement,why;
        Rule(String p,String r,String why){pattern=Pattern.compile(p,CI);replacement=r;this.why=why;}
    }
    private static void english(String prefix,String bad,String correct,String why) {
        EN.add(new Rule("\\b(?:"+prefix+")\\s+("+bad+")\\b",correct,why));
    }
    private static void forms(String... words){
        for(String w:words)AGREEMENT.put(Writing.key(w),words);
    }
    static{
        String agreement="Subject and verb";
        String singular="he|she|it|this|that|everyone|someone|nobody|somebody|each";
        String plural="you|they|we|these|those|the children|the books|the keys|my friends";
        english("I","is|are","am",agreement);
        english("I","has","have",agreement);
        english(singular,"have","has",agreement);
        english(singular,"are|am","is",agreement);
        english(singular,"were","was",agreement);
        english(singular,"do","does",agreement);
        english(singular,"don't|don’t","doesn't",agreement);
        english(plural,"is|am","are",agreement);
        english(plural,"was","were",agreement);
        english(plural,"has","have",agreement);
        english(plural,"does","do",agreement);
        english(plural,"doesn't|doesn’t","don't",agreement);
        english("there","is(?=\\s+(?:two|three|four|many|several|lots))","are",agreement);
        String[] verbs={"go:goes","come:comes","eat:eats","want:wants","need:needs","like:likes",
                "live:lives","know:knows","speak:speaks","walk:walks","work:works","play:plays",
                "write:writes","think:thinks","look:looks","make:makes","take:takes","read:reads",
                "say:says","feel:feels","try:tries","watch:watches","use:uses","love:loves","run:runs",
                "teach:teaches","study:studies","seem:seems","call:calls","sound:sounds","mean:means"};
        String modal="can|cannot|can't|could|would|will|may|might|must|should|shall|do not|does not|did not|didn't|doesn't|don't";
        for(String pair:verbs){
            String[] v=pair.split(":");
            english(singular,v[0],v[1],agreement);
            english(plural+"|I|"+modal,v[1],v[0],"Verb form");
        }
        for(String pair:new String[]{"went:go","came:come","ate:eat","had:have","did:do","saw:see","made:make",
                "took:take","wrote:write","said:say","got:get","bought:buy","spoke:speak","knew:know","gave:give"}){
            String[] v=pair.split(":");english(modal,v[0],v[1],"Verb form");
        }
        for(String pair:new String[]{"went:gone","saw:seen","ate:eaten","wrote:written","took:taken",
                "did:done","spoke:spoken","gave:given","broke:broken","knew:known","came:come"}){
            String[] v=pair.split(":");english("have|has|had",v[0],v[1],"Past participle");
        }
        EN.add(new Rule("\\b(a)(?=\\s+(?:[aei][a-z]+|o(?!ne\\b|nce\\b)[a-z]+|hour|honest|umbrella|uncle|urgent)\\b)","an","Article"));
        EN.add(new Rule("\\b(an)(?=\\s+(?:[bcdfgjklmnpqrstvwxz][a-z]+|university|unicorn|user|unique|useful|one)\\b)","a","Article"));
        EN.add(new Rule("\\b(?:want|wants|wanted|need|needs|needed)\\s+(go|eat|see|talk|speak|buy|find|meet|learn|call|get|visit)\\b","to $1","Missing to"));
        EN.add(new Rule("\\b(?:two|three|four|five|six|seven|eight|nine|ten|several|many|both)\\s+(car|book|day|month|year|hour|minute|week|friend|person|word|message|thing|apple)\\b","$1s","Plural noun"));
        EN.add(new Rule("\\b(?:between you and|to|for)\\s+(I)(?=[.?!,]|$)","me","Object pronoun"));
        EN.add(new Rule("\\b(driving license)\\b","driving licence","UK noun"));
        EN.add(new Rule("\\b(your)(?=\\s+(?:welcome|right|going|amazing|late|wrong|here)\\b)","you're","Contraction"));
        EN.add(new Rule("\\b(its)(?=\\s+(?:raining|snowing|been|going to|time to)\\b)","it's","Contraction"));
        EN.add(new Rule("\\b(could|would|should|must)\\s+(of)(?=\\s+\\w+)","$1 have","Auxiliary verb"));
        forms("আছি","আছ","আছেন","আছে");forms("ছিলাম","ছিলে","ছিলেন","ছিল");
        forms("যাই","যাও","যান","যায়");forms("যাচ্ছি","যাচ্ছ","যাচ্ছেন","যাচ্ছে");
        forms("যাব","যাবে","যাবেন","যাবে");forms("গেছি","গেছ","গেছেন","গেছে");
        forms("করছি","করছ","করছেন","করছে");forms("করি","করো","করেন","করে");
        forms("করব","করবে","করবেন","করবে");forms("করেছি","করেছ","করেছেন","করেছে");
        forms("আসি","আসো","আসেন","আসে");forms("আসব","আসবে","আসবেন","আসবে");
        forms("এসেছি","এসেছ","এসেছেন","এসেছে");forms("আসছি","আসছ","আসছেন","আসছে");
        forms("খাই","খাও","খান","খায়");forms("খাব","খাবে","খাবেন","খাবে");
        forms("খাচ্ছি","খাচ্ছ","খাচ্ছেন","খাচ্ছে");forms("খেয়েছি","খেয়েছ","খেয়েছেন","খেয়েছে");
        forms("লিখি","লেখো","লেখেন","লেখে");forms("লিখছি","লিখছ","লিখছেন","লিখছে");
        forms("পড়ি","পড়ো","পড়েন","পড়ে");forms("পড়ছি","পড়ছ","পড়ছেন","পড়ছে");
        forms("চাই","চাও","চান","চায়");forms("থাকি","থাকো","থাকেন","থাকে");
        forms("দেখি","দেখো","দেখেন","দেখে");forms("জানি","জানো","জানেন","জানে");
        forms("বলি","বলো","বলেন","বলে");forms("পারব","পারবে","পারবেন","পারবে");
        forms("পারছি","পারছ","পারছেন","পারছে");forms("পারি","পারো","পারেন","পারে");
        forms("ছিলাম","ছিলে","ছিলেন","ছিলো");
        for(String[] p:new String[][]{{"আছো","আছ"},{"যাচ্ছো","যাচ্ছ"},{"করছো","করছ"},{"খাচ্ছো","খাচ্ছ"},
                {"যাবো","যাব"},{"করবো","করব"},{"আসবো","আসব"},{"খাবো","খাব"},{"পারবো","পারব"},
                {"করেছো","করেছ"},{"দেখেছো","দেখেছ"},{"এসেছো","এসেছ"},{"গেছো","গেছ"}}){
            String[] family=AGREEMENT.get(p[1]);if(family!=null)AGREEMENT.put(p[0],family);
        }
        BD.add(new Rule(BOUND+"([\\p{L}\\p{M}]+(?:গুলো|গুলি))রা"+STOP,"$1","বহুবচন"));
        BD.add(new Rule(BOUND+"(কেনো)(?=\\s+(?:তুমি|সে|আপনি|আমি))","কেন","প্রশ্ন"));
    }
    static Edit inspect(String sentence,boolean bn) {
        if(sentence.length()<3||sentence.length()>450 || sentence.contains("://")||sentence.contains("@"))return null;
        Matcher repeat=DUP.matcher(sentence);
        if(repeat.find() && !bn && !Arrays.asList("had","that","very","really","bye","no","so","go","well").contains(Writing.key(repeat.group(1))))
            return new Edit(repeat.start(),repeat.end(),repeat.group(1),"Repeated word");
        if(bn){
            Matcher p=PRONOUN.matcher(sentence);
            Matcher v=VERB.matcher(sentence);
            if(p.find()&&v.find(p.end())){
                String middle=sentence.substring(p.end(),v.start());
                if(!middle.matches(".*(?:[।,;!?]|(?:আমি|তুমি|আপনি|সে |তিনি|তারা|যে |এবং|আর |কিন্তু)).*")){
                    String[] forms=AGREEMENT.get(Writing.key(v.group(1)));
                    if(forms!=null){
                        String subj=p.group(1);
                        int person=subj.startsWith("আম")?0:subj.startsWith("তু")||subj.startsWith("তোম")?1:
                                subj.startsWith("আপ")||subj.equals("তিনি")||subj.equals("তাঁরা")?2:3;
                        String actual=Writing.key(v.group(1));
                        String correct=forms[person];
                        if(!actual.equals(Writing.key(correct))&&!actual.equals(Writing.key(correct+"ো")) &&
                                !(actual.equals("ছিল")&&correct.equals("ছিলো"))){
                            return new Edit(v.start(1),v.end(1),correct,"কর্তা ও ক্রিয়া");
                        }
                    }
                }
            }
        }
        for(Rule rule:bn?BD:EN){
            Matcher m=rule.pattern.matcher(sentence);
            if(m.find()){
                int start=m.start(1),end=m.end(1);
                String change=rule.replacement.replace("$1",m.group(1));
                if(m.group(1).equalsIgnoreCase("person")&&change.endsWith("s"))change="people";
                if(m.groupCount()>1){start=m.start();end=m.end();}
                else if(bn && m.group().endsWith("রা"))end=m.end();
                if(!bn&&Character.isUpperCase(sentence.charAt(start))&&!m.group(1).equals("I"))
                    change=Writing.title(change);
                if(!change.equals(sentence.substring(start,end)))return new Edit(start,end,change,rule.why);
            }
        }
        return null;
    }

    static Edit diff(String raw,String improved){
        if(raw.equals(improved)||improved.isEmpty())return null;
        int start=0;
        while(start<Math.min(raw.length(),improved.length())&&raw.charAt(start)==improved.charAt(start))start++;
        while(start>0&&Writing.wordChar(raw.charAt(start-1)))start--;
        int a=raw.length(),b=improved.length();
        while(a>start && b>start && raw.charAt(a-1)==improved.charAt(b-1)){a--;b--;}
        while(a<raw.length()&&b<improved.length()&&Writing.wordChar(raw.charAt(a))){a++;b++;}
        if(a==start&&a<raw.length()&&b<improved.length()){
            while(a<raw.length()&&b<improved.length()&&!Character.isWhitespace(raw.charAt(a))){a++;b++;}
        }
        return new Edit(start,a,improved.substring(start,b),"Review grammar");
    }
}
