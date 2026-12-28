package io.jora.keyboard;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Unicode editing and sentence-boundary rules shared by the IME and text service. */
final class Writing {
    private Writing() {}
    static final Locale UK = Locale.UK;
    static final Locale BD = new Locale("bn","BD");
    static final String VOWELS = "অআইঈউঊঋএঐওঔ";
    static final String MARKS = " ািীুূৃেৈোৌ";
    static final String HASANT = "্";
    private static final Set<String> TITLES = new HashSet<>(Arrays.asList(
            "mr","mrs","ms","dr","prof","st","rev","sr","jr","e.g","i.e","vs","no","fig","etc","dept"));
    private static final Pattern SPACE = Pattern.compile("[\\s\\p{Z}]+");

    static boolean bengali(int c) { return c>=0x980 && c<=0x9ff; }
    static boolean bangla(String s) {
        for (int i=0;i<s.length();i++) if (bengali(s.charAt(i))) return true;
        return false;
    }
    static String key(String s) {
        return Normalizer.normalize(s.replace('’','\''),Normalizer.Form.NFC).toLowerCase(UK);
    }
    static boolean mark(int c) {
        int t=Character.getType(c);
        return t==Character.NON_SPACING_MARK || t==Character.COMBINING_SPACING_MARK
                || t==Character.ENCLOSING_MARK || c==0x200d || c==0x200c;
    }
    static boolean wordChar(int c) {
        return Character.isLetter(c) || mark(c) || c=='\'' || c=='’' || c=='-';
    }
    static boolean simpleWord(String s) {
        if (s.isEmpty() || s.length()>44 || !Character.isLetter(s.codePointAt(0))) return false;
        for (int i=0;i<s.length();i++) if (!wordChar(s.charAt(i))) return false;
        return true;
    }
    static String lastWord(CharSequence text) {
        int end=text.length(),start=end;
        while (start>0 && wordChar(text.charAt(start-1))) start--;
        return text.subSequence(start,end).toString();
    }
    static boolean end(int c) {return c=='.'||c=='!'||c=='?'||c=='।'||c=='\n'||c=='…';}
    static String sentence(String s) {
        int e=s.length();
        while(e>0 && Character.isWhitespace(s.charAt(e-1)) && s.charAt(e-1)!='\n') e--;
        int i=e;
        while(i>0 && end(s.charAt(i-1)) && s.charAt(i-1)!='\n')i--;
        while(i>0 && !end(s.charAt(i-1)))i--;
        return s.substring(i,e).trim();
    }
    static String[] context(String s) {
        int left=s.length(),n=0;
        String[] words=new String[12];
        while(left>0 && n<words.length) {
            char c=s.charAt(left-1);
            if(end(c))break;
            if(!wordChar(c)){left--;continue;}
            int to=left;
            while(left>0 && wordChar(s.charAt(left-1)))left--;
            if(to-left>40 || (left>0 && "@/".indexOf(s.charAt(left-1))>=0))break;
            if(Character.isLetter(s.charAt(left))) words[words.length-1-n++]=s.substring(left,to);
        }
        return Arrays.copyOfRange(words,words.length-n,words.length);
    }
    static String history(String s) {return String.join(" ",context(s));}
    static String[] split(String s){return s.trim().isEmpty()?new String[0]:SPACE.split(s.trim());}
    static boolean capStart(String before) {
        int i=before.length();
        while(i>0 && " \t\"“”‘’'([{".indexOf(before.charAt(i-1))>=0)i--;
        if(i==0)return true;
        char c=before.charAt(i-1);
        if(c=='\n')return true;
        if(!end(c)||i==before.length())return false;
        if(c=='.'){
            int j=i-1;
            while(j>0&&(Character.isLetter(before.charAt(j-1))||before.charAt(j-1)=='.'))j--;
            String tail=before.substring(j,i-1);
            if(TITLES.contains(key(tail)) || (tail.length()==1&&Character.isUpperCase(tail.charAt(0))))return false;
        }
        return true;
    }
    static String title(String s) {
        return s.isEmpty()?s:Character.toUpperCase(s.charAt(0))+s.substring(1);
    }
    static String restoreCase(String form,String typed) {
        if(typed.isEmpty()||bangla(typed)) return form;
        if(typed.length()>1 && typed.equals(typed.toUpperCase(UK))) return form.toUpperCase(UK);
        return Character.isUpperCase(typed.charAt(0))?title(form):form;
    }
    static boolean mixedCase(String text) {
        for (int i=1;i<text.length();i++) if(Character.isUpperCase(text.charAt(i)))return true;
        return false;
    }
    static boolean consonantEnd(String s) {
        if(s.isEmpty())return false;
        int i=s.length()-1;
        if(s.charAt(i)=='়'&&i>0)i--;
        char c=s.charAt(i);
        return (c>='ক'&&c<='হ') || c=='ড়' || c=='ঢ়'||c=='য়';
    }
    /** Use dependent vowel forms after a consonant. A long hold can always force the other form. */
    static String dependent(String input,String active) {
        if(input.length()!=1||!consonantEnd(active))return input;
        int i=VOWELS.indexOf(input.charAt(0));
        return i>0?String.valueOf(MARKS.charAt(i)):input;
    }
    static boolean looksTechnical(String before) {
        int n=before.length();
        for (int i=n-1;i>=0 && n-i<=64;i--) {
            char c=before.charAt(i);
            if(Character.isWhitespace(c))break;
            if("@#/_=\\:".indexOf(c)>=0 || Character.isDigit(c))return true;
        }
        return false;
    }
    /** UTF-16 units in the last editing step. Keep emoji sequences and combining marks intact. */
    static int deleteUnits(String s) {
        if(s.isEmpty())return 0;
        int n=s.length(), c=s.codePointBefore(n);
        if(bengali(c)) {
            // Remove the last sign, consonant or virama in a conjunct, without breaking a nukta pair.
            if(c=='়' && n>1 && "ডঢয".indexOf(s.charAt(n-2))!=-1)return 2;
            return 1;
        }
        int i=n;
        if (c>=0x1f1e6 && c<=0x1f1ff) {
            int count=0;
            while(i>0) {
                int f=s.codePointBefore(i);
                if(f<0x1f1e6||f>0x1f1ff)break;
                count++;i-=Character.charCount(f);
            }
            return count%2==0?4:2;
        }
        do {
            do {
                c=s.codePointBefore(i);i-=Character.charCount(c);
            } while(i>0 && (mark(c) || (c>=0x1f3fb&&c<=0x1f3ff) || (c>=0xe0020&&c<=0xe007f)));
            if(i==0 || s.charAt(i-1)!=0x200d)break;
            i--;
        } while(i>0);
        return n-i;
    }
    static int previousWordUnits(String text) {
        int i=text.length();
        while(i>0 && Character.isWhitespace(text.charAt(i-1)))i--;
        if(i>0&&!wordChar(text.charAt(i-1)))return text.length()-i+deleteUnits(text.substring(0,i));
        while(i>0&&wordChar(text.charAt(i-1)))i--;
        return text.length()-i;
    }
}
