package io.jora.keyboard;

import java.util.*;

/** Physical letter geometry is also used to price substitutions and match glide paths. */
final class Keys {
    static final String[][] UK = { chars("qwertyuiop"),chars("asdfghjkl"),chars("zxcvbnm") };
    static final String[][] BD = { chars("অআইঈউঊএঐওঔ"),chars("কখগঘঙচছজঝঞ"),
            chars("টঠডঢণতথদধন"),chars("পফবভমযরলশষ"),
            {"স","হ","ড়","ঢ়","য়","ৎ","্য","ঋ","্"} };
    static final String[] SYMBOL = {"1 2 3 4 5 6 7 8 9 0","@ # £ _ & - + ( ) /","* \" ' : ; ! ?"};
    static final String[] MORE = {"~ ` | • √ π ÷ × ¶ ∆","€ ¥ $ ¢ ^ ° = { } \\","% © ® ™ ✓ [ ]"};
    static final String[] BD_SYMBOL = {"১ ২ ৩ ৪ ৫ ৬ ৭ ৮ ৯ ০","@ # ৳ _ & - + ( ) /","* \" ' : ; ! ?"};
    static final String[] BD_MORE = {"1 2 3 4 5 6 7 8 9 0","£ $ % ^ = × ÷ { } \\","ঁ ং ঃ ঋ ৃ [ ]"};
    private static final int[] xs=new int[2600], ys=new int[2600];
    static {
        Arrays.fill(xs,-100);
        for(String[][] table:new String[][][]{UK,BD}){
            for(int i=0;i<table.length;i++) {
                int indent=table==UK?(i==1?1:i==2?3:0):0;
                for(int j=0;j<table[i].length;j++){
                    String text=table[i][j];
                    if(text.length()==1 && text.charAt(0)<xs.length)place(text.charAt(0),indent+2*j,2*i);
                }
            }
        }
        for(int i=1;i<Writing.VOWELS.length();i++){
            char v=Writing.VOWELS.charAt(i);
            place(Writing.MARKS.charAt(i),xs[v],ys[v]);
        }
    }
    private static void place(char c,int x,int y){xs[c]=x;ys[c]=y;}
    static int x(char c){return c<xs.length?xs[c]:-100;}
    static int y(char c){return c<ys.length?ys[c]:-100;}
    static int cost(char a,char b,boolean bn) {
        if(a==b)return 0;
        if(bn){
            if(pair(a,b,'ি','ী')||pair(a,b,'ু','ূ')||pair(a,b,'ই','ঈ')||
               pair(a,b,'ন','ণ')||pair(a,b,'য','জ')||("শষস".indexOf(a)>=0&&"শষস".indexOf(b)>=0))return 6;
        }
        if(x(a)>=0&&x(b)>=0){
            int dx=x(a)-x(b),dy=y(a)-y(b);
            if(dx*dx+dy*dy<=5)return 6;
            if(dx*dx+dy*dy<=9)return 8;
        }
        return 11;
    }
    private static boolean pair(char a,char b,char x,char y){return a==x&&b==y||a==y&&b==x;}
    static String[] chars(String s) {
        String[] r=new String[s.length()];
        for(int i=0;i<s.length();i++)r[i]=String.valueOf(s.charAt(i));
        return r;
    }
    static String digit(int i,boolean bn){return String.valueOf((char)((bn?'০':'0')+i%10));}
    static String visual(String c) {
        if(c.isEmpty())return c;
        return Writing.mark(c.codePointAt(0))?"◌"+c:c;
    }
    private Keys(){}
}
