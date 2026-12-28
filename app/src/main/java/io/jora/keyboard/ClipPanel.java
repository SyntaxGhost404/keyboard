package io.jora.keyboard;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.*;

/** A real scrolling, accessible clipboard. It lives entirely inside the IME's safe rectangle. */
final class ClipPanel extends FrameLayout {
    private static final int FILL=LayoutParams.MATCH_PARENT,WRAP=LayoutParams.WRAP_CONTENT;
    private static final String CURRENT="current";
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final Config cfg;
    private final Clips clips;
    private final Board owner;
    private final KeyArt art;
    private final int[] c;
    private final float density;
    private final LinearLayout content,header,sections;
    private final ScrollView scroll;
    private FrameLayout overlay;
    private final LinkedHashSet<String> selected=new LinkedHashSet<>();
    private final LinkedHashMap<String,Clips.Entry> entries=new LinkedHashMap<>();
    private boolean editing;
    private int columns;
    private final Runnable refreshExpiry=this::reload;

    ClipPanel(Board board,Config options,Clips clips,KeyArt icons){
        super(board.getContext());
        owner=board;cfg=options;this.clips=clips;art=icons;
        density=getResources().getDisplayMetrics().density;
        c=Board.palette(options);
        setBackgroundColor(c[0]);
        setClickable(true);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        content=group(false);
        header=group(true);header.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(header,new LinearLayout.LayoutParams(FILL,dp(46)));
        scroll=new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        sections=group(false);
        sections.setPadding(dp(8),0,dp(8),dp(12));
        scroll.addView(sections,new LayoutParams(FILL,WRAP));
        content.addView(scroll,new LinearLayout.LayoutParams(FILL,0,1));
        addView(content,new LayoutParams(FILL,FILL));
        columns=2;
        reload();
    }
    private int dp(float dp){return Math.round(dp*density);}
    private LinearLayout group(boolean horizontal){
        LinearLayout group=new LinearLayout(getContext());
        group.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        return group;
    }
    private GradientDrawable surface(int color,float corner){
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);d.setCornerRadius(dp(corner));
        return d;
    }
    private void target(View v,String name,int background,float radius,Runnable onTap){
        v.setContentDescription(name);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf((c[4]&0xffffff)|0x24000000),
                surface(background,radius),surface(Color.WHITE,radius)));
        v.setOnClickListener(b->{owner.clipFeedback(false);onTap.run();});
        v.setFocusable(true);
    }
    private TextView text(String value,float size,int color,boolean medium){
        TextView label=new TextView(getContext());
        label.setText(value);label.setTextSize(TypedValue.COMPLEX_UNIT_DIP,size);
        label.setTypeface(medium?MEDIUM:Typeface.DEFAULT);
        label.setTextColor(color);label.setIncludeFontPadding(false);
        label.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        label.setTextDirection(TEXT_DIRECTION_FIRST_STRONG_LTR);
        label.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        label.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        return label;
    }
    private final class Mark extends View{
        final String glyph;
        final int tint;
        final float size;
        Mark(String glyph,int tint,float size){
            super(ClipPanel.this.getContext());
            this.glyph=glyph;this.tint=tint;this.size=size;
        }
        @Override protected void onDraw(Canvas canvas){
            float cx=getWidth()/2f,cy=getHeight()/2f;
            if(glyph.equals("switch")){
                Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
                boolean on=cfg.yes("history");
                int track=on?c[3]:c[1];
                paint.setColor(track);
                canvas.drawRoundRect(cx-dp(18),cy-dp(10),cx+dp(18),cy+dp(10),dp(10),dp(10),paint);
                if(!on){
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1.5f));paint.setColor(c[5]);
                    canvas.drawRoundRect(cx-dp(18),cy-dp(10),cx+dp(18),cy+dp(10),dp(10),dp(10),paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                paint.setColor(on?c[6]:c[5]);
                canvas.drawCircle(cx+dp(on?8:-8),cy,dp(on?7:6),paint);
            }else art.draw(canvas,glyph,cx,cy,dp(size),tint);
        }
    }
    private void control(String glyph,String label,Runnable tap){
        Mark mark=new Mark(glyph,c[4],22);
        target(mark,label,0,24,tap);
        header.addView(mark,new LinearLayout.LayoutParams(dp(glyph.equals("switch")?54:44),dp(42)));
    }
    private void bar(){
        header.removeAllViews();
        control("back",editing?"Exit selection":"Back to keyboard",()->{if(!back())owner.closePanel();});
        TextView title=text(editing?(selected.isEmpty()?"Select clips":selected.size()+" selected"):"Clipboard",18,c[4],true);
        title.setPadding(dp(4),0,0,0);
        title.setSingleLine(true);title.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(title,new LinearLayout.LayoutParams(0,FILL,1));
        if(!editing){
            control("switch",cfg.yes("history")?"Turn off clipboard history":"Turn on clipboard history",()->{
                boolean enable=!cfg.yes("history");cfg.set("history",enable);
                clips.start(enable);reload();scroll.scrollTo(0,0);
            });
            control("edit","Edit clipboard",()->{editing=true;repaint();});
        }else if(selected.isEmpty()){
            control("plus","Add clip",()->owner.open("clipAdd"));
        }else{
            boolean pinnable=false,unpinnable=false;
            for(String id:selected){
                if(entries.get(id).pinned)unpinnable=true;else pinnable=true;
            }
            if(pinnable)control("pin","Pin selected clips",()->modify(true));
            if(unpinnable)control("unpin","Unpin selected clips",()->modify(false));
            control("trash","Delete selected clips",this::delete);
        }
        header.setPadding(dp(2),0,dp(6),0);
    }
    private void modify(boolean pin){
        if(pin&&selected.contains(CURRENT))clips.save(entries.get(CURRENT).text);
        clips.setPinned(selected,pin);changed();
    }
    private void delete(){clips.removeAll(selected);changed();}
    private void changed(){editing=false;selected.clear();reload();}
    boolean back(){
        if(overlay!=null){dismiss();return true;}
        if(editing){editing=false;selected.clear();repaint();return true;}
        return false;
    }
    private void dismiss(){
        if(overlay!=null){
            removeView(overlay);overlay=null;
            content.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            selected.clear();
        }
    }
    @Override protected void onDetachedFromWindow(){
        removeCallbacks(refreshExpiry);super.onDetachedFromWindow();
    }
    void reload(){
        removeCallbacks(refreshExpiry);
        dismiss();entries.clear();
        long expires=Long.MAX_VALUE;
        boolean history=cfg.yes("history");
        List<Clips.Entry> recent=clips.recent();
        if(!history){
            String now=clips.read(false);
            boolean alreadySaved=false;
            for(Clips.Entry entry:recent)if(entry.pinned&&entry.text.equals(now)){alreadySaved=true;break;}
            if(!now.trim().isEmpty()&&!alreadySaved)entries.put(CURRENT,new Clips.Entry("c0",now));
        }
        for(Clips.Entry entry:recent){
            if(!entry.pinned&&!history)continue;
            entries.put(entry.key,entry);
            if(!entry.pinned)expires=Math.min(expires,entry.when+Clips.LIFETIME);
        }
        if(expires!=Long.MAX_VALUE)postDelayed(refreshExpiry,Math.max(1,expires-System.currentTimeMillis()+1));
        selected.retainAll(entries.keySet());
        repaint();
    }
    private void repaint(){
        bar();sections.removeAllViews();
        section(false);section(true);
        boolean history=cfg.yes("history");
        if(entries.isEmpty()){
            Mark icon=new Mark("clip",c[5],34);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(FILL,dp(44));
            lp.topMargin=dp(16);sections.addView(icon,lp);
            help(history?"No clips yet":"Clipboard history is off",16,true);
            help(history?"Copy text to see it here. Unpinned clips expire after an hour.":
                    "Turn on the switch to keep copied text here for one hour.",14,false);
        }else if(!history)help("History is off. Pinned clips stay saved.",13,false);
    }
    private void help(String message,float size,boolean medium){
        TextView label=text(message,size,medium?c[4]:c[5],medium);
        label.setGravity(Gravity.CENTER);label.setPadding(dp(16),dp(5),dp(16),dp(4));
        sections.addView(label,new LinearLayout.LayoutParams(FILL,WRAP));
    }
    private void section(boolean pinned){
        ArrayList<String> ids=new ArrayList<>();
        for(Map.Entry<String,Clips.Entry> e:entries.entrySet())
            if(e.getValue().pinned==pinned&&(!editing||!e.getKey().equals(CURRENT)))ids.add(e.getKey());
        if(ids.isEmpty())return;
        String heading=pinned?"Pinned":cfg.yes("history")?"Recent":"Current";
        TextView label=text(heading,13,c[5],true);
        label.setPadding(dp(6),dp(3),0,dp(1));
        sections.addView(label,new LinearLayout.LayoutParams(FILL,dp(29)));
        for(int start=0;start<ids.size();start+=columns){
            LinearLayout row=group(true);row.setBaselineAligned(false);
            sections.addView(row,new LinearLayout.LayoutParams(FILL,WRAP));
            for(int i=0;i<columns;i++){
                int index=start+i;
                FrameLayout card=index<ids.size()?preview(ids.get(index),false):new FrameLayout(getContext());
                LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,FILL,1);
                params.setMargins(dp(4),dp(4),dp(4),dp(4));
                row.addView(card,params);
            }
        }
    }
    private FrameLayout preview(String id,boolean elevated){
        Clips.Entry item=entries.get(id);
        boolean picked=editing&&selected.contains(id);
        FrameLayout tile=new FrameLayout(getContext());
        String excerpt=item.text.length()<=640?item.text:item.text.substring(0,640)+"…";
        TextView body=text(excerpt,15,c[picked?6:4],false);
        body.setGravity(Gravity.TOP|Gravity.START);
        body.setMaxLines(elevated?7:4);body.setEllipsize(TextUtils.TruncateAt.END);
        body.setLineSpacing(dp(1.5f),1);
        body.setPadding(dp(12),dp(11),dp(editing?34:12),dp(11));
        tile.addView(body,new LayoutParams(FILL,WRAP));
        tile.setMinimumHeight(dp(54));
        if(elevated){tile.setBackground(surface(c[1],12));return tile;}
        target(tile,excerpt,c[picked?3:1],11,()->{
            if(editing){
                if(!selected.add(id))selected.remove(id);
                repaint();
            }else paste(id);
        });
        if(editing){
            Mark mark=new Mark(picked?"check":"",c[picked?6:5],18);
            GradientDrawable badge=surface(0,12);
            badge.setStroke(dp(1.5f),c[picked?6:5]);mark.setBackground(badge);
            LayoutParams lp=new LayoutParams(dp(19),dp(19),Gravity.RIGHT|Gravity.TOP);
            lp.setMargins(0,dp(9),dp(8),0);tile.addView(mark,lp);
            tile.setSelected(picked);
        }else tile.setOnLongClickListener(v->{
            owner.clipFeedback(true);
            menu(id,tile);return true;
        });
        return tile;
    }
    private void paste(String id){
        Clips.Entry e=entries.get(id);
        if(e!=null)owner.pasteClip(e.text);
        dismiss();
    }
    private void action(LinearLayout menu,String icon,String caption,int height,Runnable onTap){
        LinearLayout item=group(true);item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(12),0,dp(8),0);
        Mark mark=new Mark(icon,c[4],21);
        item.addView(mark,new LinearLayout.LayoutParams(dp(23),FILL));
        TextView label=text(caption,15,c[4],false);
        label.setPadding(dp(11),0,0,0);
        item.addView(label,new LinearLayout.LayoutParams(0,FILL,1));
        target(item,caption,0,8,onTap);
        menu.addView(item,new LinearLayout.LayoutParams(FILL,height));
    }
    private static int clamp(int n,int lo,int hi){return Math.max(lo,Math.min(n,hi));}
    private void menu(String id,View original){
        if(!entries.containsKey(id)||overlay!=null||getWidth()<1)return;
        Rect anchor=new Rect(0,0,original.getWidth(),original.getHeight());
        offsetDescendantRectToMyCoords(original,anchor);
        selected.clear();selected.add(id);
        overlay=new FrameLayout(getContext());
        overlay.setBackgroundColor(0x99000000);overlay.setOnClickListener(v->dismiss());
        content.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        int pad=dp(10),gap=dp(8);
        int inner=getWidth()-pad*2,limit=getHeight()-pad*2;
        int menuWidth=Math.min(dp(137),Math.round(inner*.44f));
        int tileWidth=Math.min(inner-menuWidth-gap,Math.max(original.getWidth(),dp(146)));
        int count=id.equals(CURRENT)?(entries.get(id).text.length()<=Clips.MAX_SAVED?2:1):3;
        int row=Math.min(dp(45),Math.max(1,(limit-dp(8))/count));
        int mh=count*row+dp(8);
        boolean onLeft=anchor.centerX()<getWidth()/2;
        int x=clamp(anchor.left,onLeft?pad:pad+menuWidth+gap,
                getWidth()-pad-tileWidth-(onLeft?menuWidth+gap:0));
        int mx=onLeft?x+tileWidth+gap:x-gap-menuWidth;
        FrameLayout highlighted=preview(id,true);
        highlighted.setElevation(dp(6));
        highlighted.measure(MeasureSpec.makeMeasureSpec(tileWidth,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.max(1,limit),MeasureSpec.AT_MOST));
        int th=highlighted.getMeasuredHeight();
        LayoutParams tileParams=new LayoutParams(tileWidth,th);
        tileParams.leftMargin=x;tileParams.topMargin=clamp(anchor.top,pad,getHeight()-th-pad);
        overlay.addView(highlighted,tileParams);
        LinearLayout menu=group(false);
        menu.setBackground(surface(c[2],14));menu.setElevation(dp(8));menu.setPadding(dp(4),dp(4),dp(4),dp(4));
        action(menu,"paste","Paste",row,()->paste(id));
        boolean pinned=entries.get(id).pinned;
        if(count>=2)action(menu,pinned?"unpin":"pin",pinned?"Unpin":"Pin",row,()->modify(!pinned));
        if(count==3)action(menu,"trash","Delete",row,this::delete);
        LayoutParams mp=new LayoutParams(menuWidth,mh);
        mp.leftMargin=mx;mp.topMargin=clamp(anchor.centerY()-mh/2,pad,getHeight()-mh-pad);
        overlay.addView(menu,mp);
        addView(overlay,new LayoutParams(FILL,FILL));
        menu.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int w=MeasureSpec.getSize(widthSpec),h=MeasureSpec.getSize(heightSpec);
        int count=w<dp(250)?1:Math.min(4,Math.max(2,w/dp(170)));
        if(count!=columns){columns=count;dismiss();repaint();}
        header.getLayoutParams().height=Math.min(dp(46),h/3);
        super.onMeasure(widthSpec,heightSpec);
    }
}
