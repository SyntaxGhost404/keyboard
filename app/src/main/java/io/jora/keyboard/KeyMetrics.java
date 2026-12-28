package io.jora.keyboard;

/**
 * IME content only, in logical pixels. The system bar is outside this coordinate system.
 * Bangladesh has five compact rows plus a full action row. English has four even rows.
 */
final class KeyMetrics {
    final float header,bar,row,bottom,inset,number;
    final int height;
    KeyMetrics(float density,boolean bangla,boolean landscape,boolean strip,boolean numbers,
               int percent,int available){
        float scale=Math.max(.75f,Math.min(1.35f,percent*.01f))*density;
        float stripDp=landscape?37:44;
        header=(strip?stripDp+(landscape?1:bangla?5:2.875f):2)*density;
        bar=strip?stripDp*density:0;
        inset=(landscape?3:bangla?7:5.625f)*density;
        float mainPitch=scale*(landscape?(bangla?29:37):(bangla?36.125f:50.625f));
        float lastPitch=scale*(landscape?37:(bangla?47.5f:50.625f));
        float digitPitch=numbers?scale*(landscape?30:39):0;
        int letters=bangla?5:3;
        float body=mainPitch*letters+lastPitch+digitPitch;
        height=Math.max(1,Math.min(available,Math.round(header+body+inset)));
        float shrink=Math.max(0,(height-header-inset)/body);
        row=mainPitch*shrink;bottom=lastPitch*shrink;number=digitPitch*shrink;
    }
}
