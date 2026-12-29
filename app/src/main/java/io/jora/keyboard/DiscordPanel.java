package io.jora.keyboard;

import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.Future;
import static io.jora.keyboard.DiscordApi.*;

/** A local search and a continuous, recycled grid. Only visible cells fetch thumbnails. */
final class DiscordPanel extends ExpressionPanel implements AbsListView.OnScrollListener {
    private final Board.Host host;
    private final DiscordLibrary library;
    private final String query;
    private final Runnable changed=this::render;
    private final HorizontalScrollView rail;
    private final LinearLayout shortcuts;
    private final ListView list;
    private final TextView status;
    private final LinearLayout empty;
    private final TextView notice,action;
    private final Rows adapter=new Rows();
    private final Paint indicator=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArrayList<Row> rows=new ArrayList<>();
    private final ArrayList<Integer> starts=new ArrayList<>();
    private DiscordImages images;
    private DiscordCatalogue catalogue;
    private String profile="";
    private List<Face> recent=Collections.emptyList();
    private boolean disposed,observing;
    private int columns=9,selected=-1;

    DiscordPanel(Board owner,Config cfg,KeyArt art,Board.Host host,String query){
        super(owner,cfg,art,"discord");
        this.host=host;this.query=query.trim();
        library=DiscordLibrary.get(getContext());
        Icon refresh=new Icon("refresh",c[4],21);
        refresh.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        refresh.setOnLongClickListener(v->{if(active())setup();return true;});
        refresh.setTooltipText("Hold for Discord settings");
        button(refresh,"Refresh Discord emoji",c[1],19,()->{
            if(owner.discordAllowed())library.refresh(true);
        });
        searchBar("Search Discord emoji",bn?"Discord ইমোজি খুঁজুন":"Search Discord emoji",this.query,
                ()->owner.open("discordFind"),()->owner.discordBrowse(""),refresh);

        rail=new HorizontalScrollView(getContext());
        rail.setHorizontalScrollBarEnabled(false);rail.setOverScrollMode(OVER_SCROLL_NEVER);
        shortcuts=group(true);shortcuts.setPadding(dp(6),0,dp(6),0);
        rail.addView(shortcuts,new LayoutParams(WRAP,FILL));
        stack.addView(rail,1,new LinearLayout.LayoutParams(FILL,dp(34)));
        status=text("",12,c[5],false);status.setVisibility(GONE);
        status.setPadding(dp(12),0,dp(12),0);
        stack.addView(status,2,new LinearLayout.LayoutParams(FILL,dp(26)));
        list=new ListView(getContext());
        list.setDivider(null);list.setDividerHeight(0);list.setSelector(new ColorDrawable(0));
        list.setItemsCanFocus(true);list.setCacheColorHint(Color.TRANSPARENT);
        list.setPadding(dp(5),0,dp(5),dp(6));list.setClipToPadding(false);
        list.setScrollBarStyle(SCROLLBARS_OUTSIDE_OVERLAY);list.setScrollBarSize(dp(2));
        if(android.os.Build.VERSION.SDK_INT>=29)
            list.setVerticalScrollbarThumbDrawable(shape((c[5]&0xffffff)|0x92000000,2));
        list.setRecyclerListener(v->{if(v instanceof Line)((Line)v).clear();});
        list.setAdapter(adapter);list.setOnScrollListener(this);
        body.addView(list,new LayoutParams(FILL,FILL));
        empty=group(false);empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(20),0,dp(20),0);
        notice=text("",14,c[4],false);notice.setMaxLines(3);
        action=text("",14,c[6],true);action.setPadding(dp(18),0,dp(18),0);
        empty.addView(notice,FILL,WRAP);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(WRAP,dp(38));
        lp.topMargin=dp(12);empty.addView(action,lp);
        body.addView(empty,new LayoutParams(FILL,FILL));
        render();
    }
    private void setup(){Config.launch(getContext(),"discord");}
    @Override boolean active(){return !disposed&&owner.discordTab()&&owner.panel().equals("discord");}
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        if(active()&&owner.discordAllowed()){
            library.observe(changed);observing=true;
            library.refresh(false);render();
        }
    }
    private void releaseImages(){
        for(int i=0;i<list.getChildCount();i++){
            View v=list.getChildAt(i);
            if(v instanceof Line)((Line)v).clear();
        }
        if(images!=null)images.close();
        images=null;
    }
    void dispose(){
        if(disposed)return;
        disposed=true;
        if(observing)library.remove(changed);
        releaseImages();
    }
    @Override protected void onDetachedFromWindow(){dispose();super.onDetachedFromWindow();}
    @Override protected void onMeasure(int ws,int hs){
        int count=Math.min(18,Math.max(4,Math.round(MeasureSpec.getSize(ws)/(40*density))));
        if(count!=columns){columns=count;if(catalogue!=null)populate();}
        rail.getLayoutParams().height=Math.min(MeasureSpec.getSize(hs)/5,dp(34));
        super.onMeasure(ws,hs);
    }

    private void message(String title,String label,Runnable click){
        empty.setVisibility(VISIBLE);
        list.setVisibility(GONE);rail.setVisibility(GONE);status.setVisibility(GONE);
        notice.setText(title);action.setVisibility(label==null?GONE:VISIBLE);
        if(label!=null){action.setText(label);button(action,label,c[3],19,click);}
    }
    private void render(){
        if(!active())return;
        DiscordLibrary.State s=library.state();
        boolean allowed=owner.discordAllowed();
        String account=allowed?s.profile:"";
        if(!profile.equals(account)){
            releaseImages();profile=account;
            catalogue=null;recent=Collections.emptyList();rows.clear();starts.clear();
            shortcuts.removeAllViews();adapter.notifyDataSetChanged();list.setSelection(0);
        }
        header.setVisibility(allowed&&s.connected()?VISIBLE:GONE);
        if(!allowed){message("Discord emoji are off in this field.",null,null);return;}
        if(!s.connected()){
            if(s.busy)message(s.status,null,null);
            else message("Connect Discord in Jora to browse\nyour server emoji here.","Set up Discord",this::setup);
            return;
        }
        if(s.catalogue.byId.isEmpty()){
            if(s.busy)message(s.status,null,null);
            else if(s.problem)message(s.status,"Discord settings",this::setup);
            else message("No custom emoji found in your servers.","Refresh",()->library.refresh(true));
            return;
        }
        if(images==null)images=new DiscordImages(library,profile);
        List<Face> used=library.recent(s);
        if(catalogue!=s.catalogue){
            catalogue=s.catalogue;recent=used;populate();
        }else if(!recent.equals(used)){
            recent=used;
            if(query.isEmpty())updateRecent();
        }
        if(rows.isEmpty()){
            message("No emoji or servers found.","Clear search",()->owner.discordBrowse(""));return;
        }
        empty.setVisibility(GONE);list.setVisibility(VISIBLE);
        rail.setVisibility(starts.size()>1?VISIBLE:GONE);
        status.setText(s.status);
        status.setVisibility(s.busy||s.problem?VISIBLE:GONE);
        if(s.problem)button(status,s.status+" Open Discord settings",0,0,this::setup);
        else{status.setOnClickListener(null);status.setClickable(false);status.setFocusable(false);status.setContentDescription(null);}
    }

    private static final class Row {
        final int section,offset;
        final String heading;
        final List<Face> items;
        Row(int section,String heading,List<Face> items,int offset){
            this.section=section;this.heading=heading;this.items=items;this.offset=offset;
        }
    }
    /** Match the category rail on the regular emoji tab, including its active underline. */
    private final class Shortcut extends TextView {
        final boolean clock;
        Shortcut(String name,int section,boolean clock){
            super(DiscordPanel.this.getContext());this.clock=clock;
            setMaxLines(1);setHorizontallyScrolling(false);setIncludeFontPadding(false);
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,13);
            setGravity(Gravity.CENTER);setPadding(dp(10),0,dp(10),dp(1));
            setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));setTextColor(c[4]);
            setEllipsize(android.text.TextUtils.TruncateAt.END);
            setMinWidth(dp(42));setMaxWidth(dp(138));
            if(!clock)setText(name);
            button(this,clock?name:"Jump to "+name,0,13,()->{
                if(clock)toTop();
                else if(section<starts.size())list.setSelectionFromTop(starts.get(section),0);
            });
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float x=getWidth()*.5f;
            if(clock)art.draw(canvas,"category0",x,getHeight()*.5f-dp(1),dp(22),c[isSelected()?7:5]);
            if(isSelected()){
                indicator.setColor(c[7]);
                canvas.drawRoundRect(x-dp(14),getHeight()-dp(2),x+dp(14),getHeight(),dp(1),dp(1),indicator);
            }
        }
    }
    private void add(String name,List<Face> items,boolean recents){
        int section=starts.size();
        starts.add(rows.size());
        rows.add(new Row(section,name,null,0));
        if(recents&&items.isEmpty())rows.add(new Row(section,null,items,0));
        for(int i=0;i<items.size();i+=columns)rows.add(new Row(section,null,items,i));
        shortcuts.addView(new Shortcut(name,section,recents),new LinearLayout.LayoutParams(recents?dp(40):WRAP,FILL));
    }
    // Avoid rebuilding hundreds of server shortcuts or reloading the entire visible grid
    // on each tap. Keep the first visible server row fixed if the recent section grows.
    private void updateRecent(){
        if(starts.size()<2)return;
        int first=list.getFirstVisiblePosition(),oldEnd=starts.get(1);
        int offset=list.getChildCount()==0?0:list.getChildAt(0).getTop();
        int count=Math.max(1,(recent.size()+columns-1)/columns),delta=1+count-oldEnd;
        boolean hint=rows.get(1).items.isEmpty()!=recent.isEmpty();
        if(delta!=0){
            rows.subList(1,oldEnd).clear();
            for(int i=1;i<starts.size();i++)starts.set(i,starts.get(i)+delta);
        }
        for(int i=0;i<count;i++){
            Row row=new Row(0,null,recent,i*columns);
            if(delta==0)rows.set(1+i,row);else rows.add(1+i,row);
        }
        if(delta!=0||hint){
            adapter.notifyDataSetChanged();
            if(first>=oldEnd)list.setSelectionFromTop(first+delta,offset);
        }else for(int i=0;i<list.getChildCount()&&first+i<=count;i++){
            View v=list.getChildAt(i);
            if(v instanceof Line)((Line)v).fill(rows.get(first+i));
        }
    }
    private void populate(){
        int oldTop=list.getFirstVisiblePosition();
        int offset=list.getChildCount()==0?0:list.getChildAt(0).getTop();
        int oldRecent=starts.size()>1?starts.get(1):0;
        rows.clear();starts.clear();shortcuts.removeAllViews();selected=-1;
        String term=query.toLowerCase(Locale.ROOT);
        if(term.startsWith("<")&&term.endsWith(">")&&term.lastIndexOf(':')>0)
            term=term.substring(term.lastIndexOf(':')+1,term.length()-1);
        else term=term.replaceAll("^:+|:+$","").trim();
        if(term.isEmpty())add(bn?"সম্প্রতি ব্যবহৃত":"Recently used",recent,true);
        for(Guild g:catalogue.servers){
            if(g.faces.isEmpty())continue;
            if(term.isEmpty()||g.name.toLowerCase(Locale.ROOT).contains(term))add(g.name,g.faces,false);
            else{
                List<Face> matches=new ArrayList<>();
                for(Face f:g.faces)if(f.name.toLowerCase(Locale.ROOT).contains(term)||f.id.equals(term))matches.add(f);
                if(!matches.isEmpty())add(g.name,matches,false);
            }
        }
        adapter.notifyDataSetChanged();
        if(oldRecent>0&&oldTop>=oldRecent&&starts.size()>1)
            list.setSelectionFromTop(Math.min(rows.size()-1,oldTop-oldRecent+starts.get(1)),offset);
        if(!rows.isEmpty())highlight(rows.get(Math.min(oldTop,rows.size()-1)).section);
    }
    @Override void toTop(){list.setSelectionFromTop(0,0);rail.smoothScrollTo(0,0);}
    private void style(int index,boolean active){
        if(index<0||index>=shortcuts.getChildCount())return;
        Shortcut v=(Shortcut)shortcuts.getChildAt(index);
        v.setSelected(active);v.setTextColor(c[active?7:4]);v.invalidate();
    }
    private void highlight(int section){
        if(selected==section)return;
        style(selected,false);selected=section;style(section,true);
        View v=shortcuts.getChildAt(section);
        if(v==null)return;
        int left=v.getLeft()-dp(7),right=v.getRight()+dp(7);
        if(left<rail.getScrollX())rail.smoothScrollTo(Math.max(0,left),0);
        else if(right>rail.getScrollX()+rail.getWidth())rail.smoothScrollTo(right-rail.getWidth(),0);
    }
    @Override public void onScroll(AbsListView v,int first,int count,int total){
        if(first>=0&&first<rows.size())highlight(rows.get(first).section);
    }
    @Override public void onScrollStateChanged(AbsListView v,int state){}

    private void insert(Face face){
        if(!active()||host==null||!owner.discordAllowed())return;
        DiscordLibrary.State current=library.state();
        if(!profile.equals(current.profile))return;
        Face live=current.catalogue.byId.get(face.id);
        if(live==null)return;
        if(host.insertDiscord(live)){
            library.remember(profile,live);
            if(active())render();
        }else if(active())Toast.makeText(getContext(),"Couldn’t insert the link.",Toast.LENGTH_SHORT).show();
    }
    private final class Rows extends BaseAdapter {
        @Override public int getCount(){return rows.size();}
        @Override public Row getItem(int position){return rows.get(position);}
        @Override public long getItemId(int position){return position;}
        @Override public int getViewTypeCount(){return 3;}
        @Override public int getItemViewType(int position){
            Row row=getItem(position);return row.heading!=null?0:row.items.isEmpty()?2:1;
        }
        @Override public boolean areAllItemsEnabled(){return false;}
        @Override public boolean isEnabled(int position){return false;}
        @Override public View getView(int position,View old,ViewGroup parent){
            Row r=getItem(position);
            if(r.heading!=null){
                TextView label=old==null?heading(""):(TextView)old;
                label.setText(r.heading);label.setPadding(dp(7),0,dp(7),0);
                label.setLayoutParams(new AbsListView.LayoutParams(FILL,dp(32)));return label;
            }
            if(r.items.isEmpty()){
                TextView tip=old==null?text(bn?"ব্যবহৃত ইমোজি এখানে দেখা যাবে":"Tap an emoji below to see it here",13,c[5],false):(TextView)old;
                tip.setLayoutParams(new AbsListView.LayoutParams(FILL,dp(44)));return tip;
            }
            Line line=old==null?new Line():(Line)old;
            if(line.getChildCount()!=columns){line.clear();line.removeAllViews();
                for(int i=0;i<columns;i++)line.addView(new Tile(),new LinearLayout.LayoutParams(0,FILL,1));
            }
            line.setLayoutParams(new AbsListView.LayoutParams(FILL,dp(44)));
            line.fill(r);return line;
        }
    }
    private final class Line extends LinearLayout {
        Line(){super(DiscordPanel.this.getContext());setOrientation(HORIZONTAL);}
        void fill(Row r){
            for(int i=0;i<getChildCount();i++)
                ((Tile)getChildAt(i)).bind(r.offset+i<r.items.size()?r.items.get(r.offset+i):null);
        }
        void clear(){for(int i=0;i<getChildCount();i++)((Tile)getChildAt(i)).bind(null);}
    }
    private final class Tile extends ImageView {
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        private Face face;
        private Future<?> pending;
        private int generation;
        Tile(){
            super(DiscordPanel.this.getContext());setScaleType(ScaleType.FIT_CENTER);
            int pad=dp(3.5f);setPadding(pad,pad,pad,pad);
            ink.setTextAlign(Paint.Align.CENTER);ink.setTextSize(dp(11));ink.setTypeface(Typeface.DEFAULT_BOLD);
            button(this,"",0,9,()->{if(face!=null)insert(face);});
        }
        private void stop(){
            generation++;
            if(pending!=null)pending.cancel(true);pending=null;
            if(getDrawable() instanceof Animatable)((Animatable)getDrawable()).stop();
            setImageDrawable(null);
        }
        void bind(Face value){
            if(face==value&&value!=null){load();return;}
            stop();face=value;
            setVisibility(value==null?INVISIBLE:VISIBLE);
            String label=value==null?null:value.label();
            setContentDescription(label);setTooltipText(label);
            load();invalidate();
        }
        private void load(){
            if(face==null||images==null||pending!=null||getDrawable()!=null||!isAttachedToWindow()||!active())return;
            int ticket=++generation;
            pending=images.load(face,d->{
                if(ticket!=generation||!active()||!isAttachedToWindow())return;
                pending=null;setImageDrawable(d);
                if(d instanceof Animatable)((Animatable)d).start();
            });
        }
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();load();}
        @Override protected void onDetachedFromWindow(){stop();super.onDetachedFromWindow();}
        @Override protected void onDraw(Canvas canvas){
            if(getDrawable()!=null){super.onDraw(canvas);return;}
            if(face==null)return;
            float x=getWidth()*.5f,y=getHeight()*.5f;
            ink.setColor(c[1]);canvas.drawCircle(x,y,Math.min(x,y)*.82f,ink);
            ink.setColor(c[5]);String s=face.name;
            canvas.drawText(s,0,s.offsetByCodePoints(0,Math.min(2,s.codePointCount(0,s.length()))),x,y+dp(4),ink);
        }
    }
}
