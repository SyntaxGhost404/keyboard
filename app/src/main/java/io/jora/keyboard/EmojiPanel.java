package io.jora.keyboard;

import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A single continuous list. Categories index rows in this list, never pages. */
final class EmojiPanel extends ExpressionPanel implements AbsListView.OnScrollListener {
    private final boolean textMode;
    private final String query;
    private Emoji emoji;
    private final ListView list;
    private final HorizontalScrollView rail;
    private final LinearLayout tabs;
    private final TextView empty;
    private final Rows adapter=new Rows();
    private final List<Row> rows=new ArrayList<>();
    private final List<Category> categories=new ArrayList<>();
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private int columns,activeGroup=-1,gridWidth;
    private boolean dirty=true;
    private FrameLayout variants;
    private final List<View> choices=new ArrayList<>();
    private boolean tracking;

    EmojiPanel(Board owner,Config cfg,KeyArt art,Emoji data,boolean textMode,String term){
        super(owner,cfg,art,textMode?"emoticons":"emoji");
        this.textMode=textMode;query=term.trim();emoji=data;
        if(textMode)header.setVisibility(GONE);
        else searchBar("Search emoji",bn?"ইমোজি খুঁজুন":"Search emoji",query,
                ()->owner.open("find"),owner::resetEmojiSearch,null);
        rail=new HorizontalScrollView(getContext());rail.setFillViewport(true);
        rail.setHorizontalScrollBarEnabled(false);rail.setOverScrollMode(OVER_SCROLL_NEVER);
        tabs=group(true);rail.addView(tabs,new LayoutParams(WRAP,FILL));
        stack.addView(rail,1,new LinearLayout.LayoutParams(FILL,dp(textMode?44:34)));
        list=new ListView(getContext());
        list.setDivider(null);list.setDividerHeight(0);list.setPadding(dp(5),0,dp(5),dp(6));
        list.setClipToPadding(false);list.setVerticalScrollBarEnabled(true);
        list.setScrollBarStyle(SCROLLBARS_OUTSIDE_OVERLAY);list.setScrollBarSize(dp(2));
        list.setScrollbarFadingEnabled(true);
        if(android.os.Build.VERSION.SDK_INT>=29)
            list.setVerticalScrollbarThumbDrawable(shape((c[5]&0xffffff)|0x92000000,2));
        list.setCacheColorHint(Color.TRANSPARENT);list.setSelector(new ColorDrawable(0));
        list.setItemsCanFocus(true);list.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        list.setAdapter(adapter);list.setOnScrollListener(this);
        body.addView(list,new LayoutParams(FILL,FILL));
        empty=text("",14,c[5],false);body.addView(empty,new LayoutParams(FILL,FILL));
        list.setEmptyView(empty);
    }
    @Override boolean active(){return owner.panel().equals(textMode?"emoticons":"emoji");}
    private boolean privateField(){return owner.noData||owner.secret||cfg.yes("incognito");}
    boolean back(){
        if(variants!=null){dismiss();return true;}
        if(!query.isEmpty()){owner.resetEmojiSearch();return true;}
        return false;
    }
    void update(Emoji data){
        if(data==emoji)return;
        emoji=data;dirty=true;requestLayout();
    }
    @Override protected void onMeasure(int ws,int hs){
        int width=MeasureSpec.getSize(ws);
        if(width>0&&(dirty||gridWidth!=width)){
            gridWidth=width;dirty=false;populate();
        }
        rail.getLayoutParams().height=Math.min(MeasureSpec.getSize(hs)/5,dp(textMode?44:34));
        super.onMeasure(ws,hs);
    }
    private void populate(){
        dismiss();rows.clear();tabs.removeAllViews();categories.clear();activeGroup=-1;
        columns=Math.max(5,Math.min(18,Math.round(gridWidth/(40*density))));
        boolean find=!query.isEmpty();
        boolean privateMode=privateField();
        if(emoji!=null){
            if(find){
                List<Emoji.Entry> results=emoji.list(0,query,privateMode);
                if(!results.isEmpty())addGroup(0,"",results,false);
            }else{
                List<String> names=textMode?emoji.textCategories:Arrays.asList(Emoji.LABEL);
                for(int i=0;i<names.size();i++){
                    List<Emoji.Entry> items=textMode?emoji.emoticons(i,privateMode):emoji.list(i,"",privateMode);
                    if(items.isEmpty())continue;
                    String name=names.get(i);
                    if(!textMode&&i==0&&cfg.get("recent","").isEmpty())name="Frequently used";
                    addGroup(i,name,items,true);
                }
            }
        }
        rail.setVisibility(categories.isEmpty()?GONE:VISIBLE);
        empty.setText(emoji==null?(bn?"লোড হচ্ছে…":"Loading…"):(bn?"কিছু পাওয়া যায়নি":"No matches"));
        adapter.notifyDataSetChanged();
        if(!rows.isEmpty())selectGroup(rows.get(0).group);
    }
    private void addGroup(int id,String title,List<Emoji.Entry> entries,boolean withTitle){
        if(withTitle){
            Category cat=new Category(id,title,rows.size());categories.add(cat);
            int min=textMode?WRAP:dp(34);
            tabs.addView(cat,new LinearLayout.LayoutParams(min,FILL,textMode?0:1));
            rows.add(new Row(id,title,null,0,0,0));
        }
        // Keep long kaomoji complete, using fewer columns in groups with wider strings.
        int count=columns;
        if(textMode){
            ink.setTextSize(dp(16));float target=dp(84);
            for(Emoji.Entry entry:entries)target=Math.max(target,ink.measureText(entry.glyph)+dp(12));
            count=Math.max(1,Math.min(8,(int)((gridWidth-dp(10))/Math.min(target,dp(170)))));
        }
        for(int i=0;i<entries.size();i+=count)
            rows.add(new Row(id,null,entries,i,Math.min(count,entries.size()-i),count));
    }
    @Override void toTop(){jump(0);}
    private void jump(int row){
        if(row>=rows.size())return;
        list.smoothScrollBy(0,0);list.setSelectionFromTop(row,0);selectGroup(rows.get(row).group);
    }
    private void selectGroup(int id){
        if(id==activeGroup)return;
        activeGroup=id;
        for(Category tab:categories){
            boolean selected=tab.group==id;
            tab.setSelected(selected);tab.setTextColor(c[selected?7:4]);tab.invalidate();
            if(!selected||tab.getWidth()==0)continue;
            int x=rail.getScrollX();
            if(tab.getLeft()<x||tab.getRight()>x+rail.getWidth())
                rail.smoothScrollTo(Math.max(0,tab.getLeft()-(rail.getWidth()-tab.getWidth())/2),0);
        }
    }
    @Override public void onScrollStateChanged(AbsListView view,int state){}
    @Override public void onScroll(AbsListView view,int first,int visible,int total){
        if(visible>0&&first<rows.size())selectGroup(rows.get(first).group);
    }
    private final class Category extends TextView {
        final int group;
        Category(int id,String title,int first){
            super(EmojiPanel.this.getContext());group=id;
            // TextView's single-line scrolling layout centres text inside a million-pixel
            // virtual line. It can shift custom-drawn category icons off screen after focus.
            setGravity(Gravity.CENTER);setIncludeFontPadding(false);
            setMaxLines(1);setHorizontallyScrolling(false);
            if(textMode){
                setText(title);setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,14);
                setPadding(dp(14),0,dp(14),0);
            }
            button(this,title,0,12,()->jump(first));
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float x=getWidth()*.5f;
            if(!textMode)art.draw(canvas,"category"+group,x,getHeight()*.5f-dp(1),dp(22),c[isSelected()?7:5]);
            if(isSelected()){
                ink.setColor(c[7]);
                canvas.drawRoundRect(x-dp(14),getHeight()-dp(2),x+dp(14),getHeight(),dp(1),dp(1),ink);
            }
        }
    }
    private static final class Row {
        final int group,offset,length,slots;
        final String title;
        final List<Emoji.Entry> entries;
        Row(int g,String label,List<Emoji.Entry> data,int start,int count,int columns){
            group=g;title=label;entries=data;offset=start;length=count;slots=columns;
        }
    }
    private final class Rows extends BaseAdapter {
        public int getCount(){return rows.size();}
        public Row getItem(int i){return rows.get(i);}
        public long getItemId(int i){return i;}
        @Override public boolean areAllItemsEnabled(){return false;}
        @Override public boolean isEnabled(int i){return false;}
        @Override public int getViewTypeCount(){return 2;}
        @Override public int getItemViewType(int i){return rows.get(i).title==null?1:0;}
        @Override public View getView(int i,View recycled,ViewGroup parent){
            Row row=rows.get(i);
            if(row.title!=null){
                TextView label=recycled==null?heading(row.title):(TextView)recycled;
                label.setText(row.title);label.setPadding(dp(7),0,dp(7),0);
                label.setLayoutParams(new AbsListView.LayoutParams(FILL,dp(33)));
                return label;
            }
            LinearLayout line=recycled==null?group(true):(LinearLayout)recycled;
            if(line.getChildCount()!=row.slots){
                line.removeAllViews();
                for(int n=0;n<row.slots;n++)line.addView(new Tile(),new LinearLayout.LayoutParams(0,FILL,1));
            }
            line.setLayoutParams(new AbsListView.LayoutParams(FILL,dp(textMode?42:45)));
            for(int n=0;n<row.slots;n++){
                Tile tile=(Tile)line.getChildAt(n);
                tile.bind(n<row.length?row.entries.get(row.offset+n):null);
            }
            return line;
        }
    }
    private void insert(String glyph){
        if(!active())return;
        if(textMode){
            if(!privateField())emoji.remember(glyph,true);
            owner.commitEmoticon(glyph);
        }else owner.commitFace(glyph);
    }
    private final class Tile extends View {
        Emoji.Entry entry;
        Tile(){
            super(EmojiPanel.this.getContext());
            button(this,"",0,15,()->{if(entry!=null)insert(entry.glyph);});
            setOnLongClickListener(v->{
                if(!active()||entry==null||entry.tones.length==0)return false;
                owner.clipFeedback(true);showVariants(this);return true;
            });
        }
        void bind(Emoji.Entry item){
            entry=item;setVisibility(item==null?INVISIBLE:VISIBLE);
            setContentDescription(item==null?null:textMode?item.glyph:item.description);
            setLongClickable(item!=null&&item.tones.length>0);
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas){
            if(entry==null)return;
            ink.setTextAlign(Paint.Align.CENTER);ink.setColor(c[4]);ink.setTextScaleX(1);
            ink.setTextSize(dp(textMode?16:30));
            float available=getWidth()-dp(textMode?10:2),width=ink.measureText(entry.glyph);
            if(width>available)ink.setTextSize(ink.getTextSize()*Math.max(1,available)/width);
            canvas.drawText(entry.glyph,getWidth()*.5f,(getHeight()-ink.ascent()-ink.descent())*.5f,ink);
            if(entry.tones.length>0){
                ink.setColor(c[5]);canvas.drawCircle(getWidth()-dp(4),getHeight()-dp(6),dp(1.3f),ink);
            }
        }
    }
    private void showVariants(Tile anchor){
        dismiss();
        Rect bounds=new Rect(0,0,anchor.getWidth(),anchor.getHeight());
        offsetDescendantRectToMyCoords(anchor,bounds);
        variants=new FrameLayout(getContext());variants.setOnClickListener(v->dismiss());
        String[] items=emoji.variants(anchor.entry);
        int n=Math.min(6,Math.max(1,(getWidth()-dp(16))/dp(36)));
        int lines=(items.length+n-1)/n;
        int size=Math.max(1,Math.min(dp(43),Math.min((getWidth()-dp(16))/n,(getHeight()-dp(14))/lines)));
        LinearLayout box=group(false);box.setBackground(shape(c[1],16));box.setElevation(dp(8));
        box.setPadding(dp(4),dp(4),dp(4),dp(4));box.setClickable(true);
        LinearLayout line=null;
        for(int i=0;i<items.length;i++){
            if(i%n==0){line=group(true);box.addView(line,FILL,size);}
            String glyph=items[i];
            TextView v=text(glyph,Math.min(29,size/density*.68f),c[4],false);
            button(v,glyph,0,12,()->{dismiss();insert(glyph);});
            choices.add(v);line.addView(v,size,size);
        }
        int w=n*size+dp(8),h=lines*size+dp(8);
        LayoutParams lp=new LayoutParams(w,h,Gravity.LEFT|Gravity.TOP);
        lp.leftMargin=Math.max(dp(4),Math.min(getWidth()-w-dp(4),bounds.centerX()-w/2));
        int y=bounds.top-h>=0?bounds.top-h:bounds.bottom;
        lp.topMargin=Math.max(0,Math.min(getHeight()-h,y));
        variants.addView(box,lp);addView(variants,new LayoutParams(FILL,FILL));
        tracking=anchor.isPressed();
        // The ListView lives between the pressed tile and this overlay. Claim the gesture
        // from the tile so sliding to a variant cannot start a second, vertical scroll.
        if(tracking)anchor.getParent().requestDisallowInterceptTouchEvent(true);
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN)tracking=false;
        if(tracking&&variants!=null){
            if(action==MotionEvent.ACTION_CANCEL)dismiss();
            else if(action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP){
                View selected=null;Rect bounds=new Rect();
                for(View v:choices){
                    bounds.set(0,0,v.getWidth(),v.getHeight());offsetDescendantRectToMyCoords(v,bounds);
                    boolean in=bounds.contains((int)e.getX(),(int)e.getY());
                    v.setPressed(in);if(in)selected=v;
                }
                if(action==MotionEvent.ACTION_UP){
                    tracking=false;
                    if(selected!=null)selected.performClick();
                }
            }
        }
        return super.dispatchTouchEvent(e);
    }
    private void dismiss(){
        if(variants!=null)removeView(variants);
        variants=null;choices.clear();tracking=false;
    }
}
