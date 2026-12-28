package io.jora.keyboard;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.view.*;
import android.widget.FrameLayout;

/**
 * Own the edge shared with System UI. Padding is outside Board, so key geometry, hit targets,
 * popups and the measured IME height all use the same safe rectangle. Never include Type.ime().
 */
final class ImeFrame extends FrameLayout {
    private final Rect delivered=new Rect(),rootBars=new Rect();
    private final int[] here=new int[2],rootOrigin=new int[2];
    private final ViewTreeObserver.OnPreDrawListener guard=this::beforeDraw;

    ImeFrame(Context context,View content,int background){
        super(context);
        setBackgroundColor(background);
        setFitsSystemWindows(false);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        addView(content,new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT,Gravity.BOTTOM));
    }
    private static void read(WindowInsets wi,Rect out){
        if(Build.VERSION.SDK_INT>=30){
            android.graphics.Insets edges=wi.getInsets(WindowInsets.Type.navigationBars()|WindowInsets.Type.displayCutout());
            out.set(edges.left,0,edges.right,edges.bottom);
        }else{
            out.set(wi.getSystemWindowInsetLeft(),0,wi.getSystemWindowInsetRight(),wi.getSystemWindowInsetBottom());
            if(Build.VERSION.SDK_INT>=28&&wi.getDisplayCutout()!=null){
                DisplayCutout cut=wi.getDisplayCutout();
                out.left=Math.max(out.left,cut.getSafeInsetLeft());
                out.right=Math.max(out.right,cut.getSafeInsetRight());
                out.bottom=Math.max(out.bottom,cut.getSafeInsetBottom());
            }
        }
    }
    private boolean apply(int left,int right,int bottom){
        if(getPaddingLeft()==left&&getPaddingRight()==right&&getPaddingBottom()==bottom)return false;
        setPadding(left,0,right,bottom);
        return true;
    }
    @Override public WindowInsets onApplyWindowInsets(WindowInsets wi){
        read(wi,delivered);
        if(!isLaidOut()||getRootWindowInsets()==null)
            apply(delivered.left,delivered.right,delivered.bottom);
        else adjust(getRootWindowInsets());
        return wi;
    }
    /** Some framework versions already place the input frame above all or part of the bar. */
    static int remaining(int bar,int suppliedByParent){
        return Math.max(0,bar-Math.max(0,suppliedByParent));
    }
    private boolean adjust(WindowInsets root){
        View decor=getRootView();
        if(root==null||decor==null||getWidth()==0||getHeight()==0)return false;
        read(root,rootBars);
        getLocationInWindow(here);decor.getLocationInWindow(rootOrigin);
        int x=here[0]-rootOrigin[0],y=here[1]-rootOrigin[1];
        int left=remaining(rootBars.left,x);
        int right=remaining(rootBars.right,decor.getWidth()-x-getWidth());
        int bottom=remaining(rootBars.bottom,decor.getHeight()-y-getHeight());
        return apply(left,right,bottom);
    }
    private boolean beforeDraw(){
        // Wait for the corrected measure before showing the first frame after a rotation/nav change.
        return !adjust(getRootWindowInsets());
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(guard);
        requestApplyInsets();
    }
    @Override protected void onDetachedFromWindow(){
        if(getViewTreeObserver().isAlive())getViewTreeObserver().removeOnPreDrawListener(guard);
        super.onDetachedFromWindow();
    }
}
