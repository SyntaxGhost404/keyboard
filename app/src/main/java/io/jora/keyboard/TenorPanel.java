package io.jora.keyboard;

import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** A keyboard child, including its search, preview and action sheet. No activity or WebView. */
final class TenorPanel extends ExpressionPanel {
    private static final int DISCOVER=0,RECENT=1,SAVED=2;
    private static final String[] EN={"Happy","Love","Thank you","Laughing","Hello","Yes","No","Good morning",
            "Happy birthday","Hug","Sorry","Excited","Facepalm","Wow","Good night","Sad","Angry","Cats"};
    private static final String[] BN={"ধন্যবাদ","হাসি","ভালোবাসা","শুভ সকাল","অভিনন্দন","শুভ জন্মদিন","হ্যালো",
            "খুশি","বাংলাদেশ","শুভ রাত্রি","দুঃখিত","রাগ","বৃষ্টি","মন খারাপ"};
    private final Board.Host host;
    private final boolean sticker;
    private final String tabName;
    private final TenorHistory history;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final LinearLayout chips,columns;
    private final HorizontalScrollView rail;
    private final ScrollView scroll;
    private final TextView status;
    private final ExecutorService actions=pool(2),previews=pool(3);
    private final List<Cell> tiles=new ArrayList<>();
    private final TenorClient.Source source;
    private TenorClient client;
    private List<TenorPage.Result> cards=Collections.emptyList();
    private List<String> reactions=Collections.emptyList(),related=Collections.emptyList();
    private String query;
    private int section,revision,cols,cellWidth,arrangedWidth;
    private List<TenorPage.Result> recent=Collections.emptyList(),saved=Collections.emptyList();
    private boolean started,disposed,working;
    private Future<?> request,transfer;
    private FrameLayout sheet;
    private Cell large;
    private final Runnable checkVisibility=this::visible;
    private static ExecutorService pool(int size){
        return Executors.newFixedThreadPool(size,job->{
            Thread t=new Thread(job,"Jora-Tenor");t.setPriority(Thread.NORM_PRIORITY-1);return t;
        });
    }
    TenorPanel(Board owner,Config cfg,KeyArt art,boolean sticker,String query,Board.Host host){
        this(owner,cfg,art,sticker,query,host,null);
    }
    TenorPanel(Board owner,Config cfg,KeyArt art,boolean sticker,String query,Board.Host host,TenorClient.Source source){
        super(owner,cfg,art,sticker?"stickers":"gif");
        this.sticker=sticker;this.host=host;this.query=query;this.source=source;
        history=new TenorHistory(cfg.app);
        tabName=sticker?(bn?"স্টিকার":"Stickers"):"GIFs";
        rail=new HorizontalScrollView(getContext());rail.setHorizontalScrollBarEnabled(false);
        rail.setOverScrollMode(OVER_SCROLL_NEVER);
        chips=group(true);chips.setGravity(Gravity.CENTER_VERTICAL);chips.setPadding(dp(5),0,dp(6),0);
        rail.addView(chips,new LayoutParams(WRAP,FILL));
        scroll=new ScrollView(getContext());scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        columns=group(false);columns.setPadding(0,0,0,dp(8));
        scroll.addView(columns,new LayoutParams(FILL,WRAP));body.addView(scroll,new LayoutParams(FILL,FILL));
        scroll.setOnScrollChangeListener((v,x,y,ox,oy)->scheduleVisible());
        status=text("",14,c[5],false);status.setMaxLines(3);status.setPadding(dp(16),0,dp(16),0);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status,new LayoutParams(FILL,FILL));
        bar();message(bn?"লোড হচ্ছে…":"Loading "+tabName.toLowerCase(Locale.ROOT)+"…",null);
    }
    @Override void toTop(){scroll.smoothScrollTo(0,0);}
    @Override String currentQuery(){return query;}
    private String topic(){
        return sticker?(bn?"স্টিকার":"stickers"):"GIFs";
    }
    private void bar(){
        String title=bn?(sticker?"স্টিকার খুঁজুন":"GIF খুঁজুন"):"Search "+tabName;
        String hint=bn?title:sticker?"Search stickers":"Search Tenor";
        boolean filtered=section!=DISCOVER;
        View clock=new Icon(section==SAVED?"saved":"category0",c[filtered?6:5],20);
        button(clock,"Recent "+tabName,filtered?c[3]:c[1],18,
                ()->load(filtered?DISCOVER:RECENT,""));
        clock.setSelected(filtered);clock.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        clock.setTooltipText("Hold for favourites");
        clock.setOnLongClickListener(v->{
            if(!active())return false;
            owner.clipFeedback(true);load(SAVED,"");return true;
        });
        searchBar(title,hint,query,()->owner.mediaSearch(sticker,query),()->load(DISCOVER,""),clock);
    }
    private void chip(String label,boolean selected,Runnable tap){
        TextView v=text(label,13,c[selected?6:4],true);v.setMaxWidth(dp(168));v.setPadding(dp(13),0,dp(13),0);
        button(v,label,selected?c[3]:c[1],18,tap);v.setSelected(selected);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(WRAP,dp(30));lp.setMargins(dp(2),0,dp(2),0);
        chips.addView(v,lp);
    }
    private void categories(){
        chips.removeAllViews();
        chips.addView(icon(section==SAVED?"saved":"favourite","Favourite "+tabName,section==SAVED,()->load(SAVED,"")),dp(38),dp(32));
        chip(bn?"জনপ্রিয়":"Trending",section==DISCOVER&&query.isEmpty(),()->load(DISCOVER,""));
        Map<String,String> all=new LinkedHashMap<>();
        if(!query.isEmpty())all.put(TenorPage.clean(query),query);
        for(String s:reactions)all.putIfAbsent(TenorPage.clean(s),s);
        if(!query.isEmpty())for(String s:related)all.putIfAbsent(TenorPage.clean(s),s);
        if(bn)for(String s:BN)all.putIfAbsent(s,s);
        if(query.isEmpty())for(String s:related.subList(0,Math.min(3,related.size())))all.putIfAbsent(TenorPage.clean(s),s);
        for(String s:EN)all.putIfAbsent(TenorPage.clean(s),s);
        for(String s:all.values()){
            if(s.trim().isEmpty())continue;
            chip(s,section==DISCOVER&&query.equals(s),()->load(DISCOVER,s));
        }
    }
    private void message(String message,Runnable retry){
        status.setBackgroundColor(0);status.setVisibility(VISIBLE);status.setText(message);status.setContentDescription(message);
        status.setOnClickListener(retry==null?null:v->{if(active())retry.run();});
        status.setClickable(retry!=null);status.setFocusable(retry!=null);
    }
    @Override boolean active(){
        return !disposed&&!owner.secret&&!owner.noData&&cfg.yes("tenor")&&!cfg.yes("incognito")&&
                owner.panel().equals(sticker?"stickers":"gif");
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        if(started||!active())return;
        started=true;
        String context=host.reactionContext();
        actions.execute(()->{
            try{
                TenorHints hints=TenorHints.get(cfg.app);
                List<String> local=context.isEmpty()?Collections.emptyList():hints.reactions(cfg.app,context);
                ui.post(()->{if(active()&&!local.isEmpty()){reactions=local;categories();}});
            }catch(IOException|RuntimeException unavailable){/* Search is independent of local predictions. */}
        });
        load(DISCOVER,query);
    }
    @Override protected void onDetachedFromWindow(){dispose();super.onDetachedFromWindow();}
    private void stopJobs(){
        revision++;
        if(request!=null)request.cancel(true);
        if(transfer!=null)transfer.cancel(true);
        if(client!=null)client.close();
        request=transfer=null;client=null;working=false;dismiss();resetGrid();
    }
    void dispose(){
        if(disposed)return;
        disposed=true;stopJobs();ui.removeCallbacksAndMessages(null);
        actions.shutdownNow();previews.shutdownNow();
    }
    boolean back(){
        if(sheet!=null){dismiss();return true;}
        if(working){load(section,query);return true;}
        if(section!=DISCOVER||!query.isEmpty()){load(DISCOVER,"");return true;}
        return false;
    }
    private void load(int next,String term){
        if(!active())return;
        stopJobs();section=next;query=term;related=Collections.emptyList();
        client=new TenorClient(cfg.app.getCacheDir(),bn,source);
        bar();categories();rail.scrollTo(0,0);
        recent=term.isEmpty()&&next!=SAVED?history.list(sticker,false):Collections.emptyList();
        saved=term.isEmpty()&&next!=RECENT?history.list(sticker,true):Collections.emptyList();
        status.setVisibility(GONE);
        if(!recent.isEmpty()||!saved.isEmpty())arrange(getWidth());
        if(next!=DISCOVER){
            if(recent.isEmpty()&&saved.isEmpty())message(next==SAVED?(bn?"পছন্দের তালিকায় রাখতে চেপে ধরুন":"Hold a "+(sticker?"sticker":"GIF")+" to add it to favourites")
                    :(bn?"সাম্প্রতিক কিছু নেই":"Your recent "+tabName+" will appear here"),null);
            return;
        }
        int token=revision;TenorClient http=client;
        if(recent.isEmpty()&&saved.isEmpty())message(bn?"লোড হচ্ছে…":"Loading "+tabName.toLowerCase(Locale.ROOT)+"…",null);
        request=actions.submit(()->{
            try{
                TenorPage page=http.search(term,sticker);
                ui.post(()->{
                    if(!active()||token!=revision)return;
                    related=page.related;cards=page.items;categories();
                    if(!working)status.setVisibility(GONE);
                    if(cards.isEmpty()&&recent.isEmpty()&&saved.isEmpty())
                        message(bn?"কিছু পাওয়া যায়নি। অন্য কিছু খুঁজুন":"No matches. Try another search.",null);
                    else if(arrangedWidth==0)arrange(getWidth());
                    else appendResults();
                });
            }catch(IOException|RuntimeException problem){
                ui.post(()->{
                    if(!active()||token!=revision)return;
                    String error=bn?"Tenor লোড হয়নি। আবার চেষ্টা করুন":"Couldn’t load Tenor. Tap to retry";
                    if(recent.isEmpty()&&saved.isEmpty())message(error,()->load(DISCOVER,term));
                    else{
                        TextView retry=text(error,14,c[5],false);
                        button(retry,error,0,12,()->load(DISCOVER,term));
                        columns.addView(retry,FILL,dp(52));
                    }
                });
            }
        });
    }

    private void resetGrid(){
        for(Cell cell:tiles)cell.release();
        tiles.clear();cards=recent=saved=Collections.emptyList();arrangedWidth=0;
        columns.removeAllViews();scroll.scrollTo(0,0);
    }
    private void arrange(int width){
        if(width<1)return;
        for(Cell cell:tiles)cell.release();
        tiles.clear();columns.removeAllViews();arrangedWidth=width;
        cols=Math.max(sticker?3:2,Math.min(sticker?8:5,width/dp(sticker?83:145)));
        cellWidth=Math.max(1,(width-dp(24)-dp(sticker?4:8)*(cols-1))/cols);
        if(!recent.isEmpty()){
            String title=(bn?"সাম্প্রতিক ":"Recent ")+topic();
            sectionTitle(title,RECENT);
            grid(recent.subList(0,section==RECENT?recent.size():Math.min(recent.size(),cols*3)),true);
        }
        if(!saved.isEmpty()){
            String title=(bn?"পছন্দের ":"Favourite ")+topic();
            sectionTitle(title,SAVED);
            grid(saved.subList(0,section==SAVED?saved.size():Math.min(saved.size(),cols*2)),false);
        }
        appendResults();
    }
    private void sectionTitle(String text,int sectionId){
        TextView label=heading(text);
        if(section==DISCOVER&&sectionId!=DISCOVER)
            button(label,text,0,10,()->load(sectionId,""));
        columns.addView(label,FILL,dp(sticker?35:37));
    }
    // Append the network response below the local sections. Existing animations, the
    // reader's scroll position and any currently held card survive a slow response.
    private void appendResults(){
        if(section==DISCOVER&&!cards.isEmpty()){
            List<TenorPage.Result> results=cards;
            if(!tiles.isEmpty()){
                Set<String> onScreen=new HashSet<>();
                for(Cell cell:tiles)onScreen.add(cell.item.id);
                results=new ArrayList<>();
                for(TenorPage.Result card:cards)if(!onScreen.contains(card.id))results.add(card);
            }
            int split=0;
            if(query.isEmpty()&&!results.isEmpty()){
                sectionTitle((bn?"জনপ্রিয় ":"Trending ")+topic(),DISCOVER);
                split=Math.min(results.size(),cols*3);
                grid(results.subList(0,split),false);
            }
            columns.addView(rail,FILL,dp(44));
            if(split<results.size())grid(results.subList(split,results.size()),false);
        }
        scheduleVisible();
    }
    private void grid(List<TenorPage.Result> results,boolean isRecent){
        LinearLayout row=group(true);
        row.setPadding(dp(12),0,dp(12),0);
        columns.addView(row,FILL,WRAP);
        int gutter=dp(sticker?4:8);
        LinearLayout[] col=new LinearLayout[cols];
        int[] heights=new int[cols];
        for(int i=0;i<cols;i++){
            col[i]=group(false);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,WRAP,1);
            if(i!=0)lp.leftMargin=gutter;
            row.addView(col[i],lp);
        }
        for(TenorPage.Result card:results){
            int n=0;
            for(int i=1;i<cols;i++)if(heights[i]<heights[n])n=i;
            int height=sticker?cellWidth:Math.max(dp(68),Math.min(Math.min(dp(186),Math.round(cellWidth*1.35f)),
                    Math.round(cellWidth/card.aspect)));
            Cell cell=new Cell(card,false);cell.fromRecents=isRecent;tiles.add(cell);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(FILL,height);
            if(heights[n]>0)lp.topMargin=gutter;
            col[n].addView(cell,lp);heights[n]+=height+lp.topMargin;
        }
    }
    @Override protected void onSizeChanged(int width,int height,int oldW,int oldH){
        super.onSizeChanged(width,height,oldW,oldH);
        if(width>0&&width!=oldW)post(()->{
            if(active()&&arrangedWidth!=getWidth()&&(!cards.isEmpty()||!recent.isEmpty()||!saved.isEmpty()))
                arrange(getWidth());
        });
        scheduleVisible();
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        super.onLayout(changed,l,t,r,b);
        // Compute offsets once per layout. The fling hot path then only checks integers.
        for(Cell cell:tiles){
            int top=cell.getTop();
            for(ViewParent p=cell.getParent();p instanceof View&&p!=scroll;p=p.getParent())top+=((View)p).getTop();
            cell.contentTop=top;
        }
        scheduleVisible();
    }
    private void scheduleVisible(){
        ui.removeCallbacks(checkVisibility);ui.post(checkVisibility);
    }
    private void visible(){
        if(!active()||client==null)return;
        int y=scroll.getScrollY(),bottom=y+scroll.getHeight();
        boolean show=getWindowVisibility()==VISIBLE&&isShown();
        for(Cell cell:tiles){
            int top=cell.contentTop,end=top+cell.getHeight();
            boolean in=show&&sheet==null&&top<bottom&&end>y&&cell.getHeight()>0;
            if(in)cell.load();
            else if(!show||end<y-cellWidth||top>bottom+cellWidth)cell.release();
            cell.animateVisible(in);
        }
        if(large!=null){if(show)large.load();large.animateVisible(show);}
    }
    @Override protected void onWindowVisibilityChanged(int visibility){
        super.onWindowVisibilityChanged(visibility);
        if(ui!=null&&!disposed)scheduleVisible();
    }
    private final class Cell extends ImageView {
        final TenorPage.Result item;
        final boolean enlarged;
        private boolean visible,failed,fromRecents;
        private final Path corners=new Path();
        private Future<?> work;
        private int loadId,contentTop;
        private String description(){return (sticker?"Sticker":"GIF")+(item.description.isEmpty()?"":" · "+item.description);}
        Cell(TenorPage.Result r,boolean big){
            super(TenorPanel.this.getContext());item=r;enlarged=big;
            setScaleType(sticker||big?ScaleType.FIT_CENTER:ScaleType.CENTER_CROP);
            setBackground(shape(sticker?Color.WHITE:c[1],sticker?5:4));
            setClipToOutline(true);
            if(Build.VERSION.SDK_INT<28)setLayerType(LAYER_TYPE_SOFTWARE,null);
            setContentDescription(description());
            if(big)return;
            setFocusable(true);
            setOnClickListener(view->{
                if(working||!active())return;
                owner.clipFeedback(false);
                if(failed){failed=false;load();return;}
                String type=TenorImages.format(sticker,host.mediaTypes());
                if(type.isEmpty()||TenorImages.PNG.equals(type))details(item,"");
                else insert(item);
            });
            setOnLongClickListener(view->{
                if(working||!active())return false;
                owner.clipFeedback(true);details(item,"",fromRecents);return true;
            });
        }
        void load(){
            if(work!=null||failed||getDrawable()!=null||!active()||client==null)return;
            TenorClient http=client;int token=revision,job=++loadId;
            int edge=Math.min(512,Math.max(128,enlarged?dp(230):cellWidth));
            work=(enlarged?actions:previews).submit(()->{
                try{
                    byte[] bytes=sticker&&Build.VERSION.SDK_INT<28?http.fullGif(item):http.preview(item);
                    if(Thread.currentThread().isInterrupted())return;
                    Drawable image=TenorImages.preview(cfg.app,bytes,edge);
                    ui.post(()->{
                        if(!active()||token!=revision||job!=loadId)return;
                        work=null;setImageDrawable(image);animateVisible(visible);
                        setContentDescription(description());
                    });
                }catch(IOException|RuntimeException unreadable){
                    ui.post(()->{
                        if(!active()||token!=revision||job!=loadId)return;
                        work=null;failed=true;invalidate();
                        setContentDescription("Retry "+item.description);
                    });
                }
            });
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            super.onSizeChanged(w,h,oldW,oldH);
            float radius=dp(enlarged?14:sticker?5:4);
            corners.rewind();corners.addRoundRect(0,0,w,h,radius,radius,Path.Direction.CW);
        }
        @Override protected void onDraw(Canvas canvas){
            int save=canvas.save();
            if(!canvas.isHardwareAccelerated())canvas.clipPath(corners);
            super.onDraw(canvas);
            canvas.restoreToCount(save);
            if(getDrawable()==null)art.draw(canvas,failed?"redo":sticker?"stickers":"gif",
                    getWidth()/2f,getHeight()/2f,dp(failed?24:25),failed?c[5]:(c[5]&0xffffff)|0x50000000);
        }
        void animateVisible(boolean value){
            visible=value;Drawable drawable=getDrawable();
            if(drawable instanceof Animatable){
                Animatable a=(Animatable)drawable;
                if(value&&!a.isRunning())a.start();
                if(!value&&a.isRunning())a.stop();
            }
        }
        void release(){
            if(work==null&&getDrawable()==null&&!failed)return;
            loadId++;if(work!=null)work.cancel(true);
            work=null;
            if(failed)setContentDescription(description());
            failed=false;animateVisible(false);
            if(getDrawable()!=null)setImageDrawable(null);
        }
    }
    private void dismiss(){
        if(large!=null){large.release();large=null;}
        if(sheet!=null){removeView(sheet);sheet=null;scheduleVisible();}
    }
    private void action(LinearLayout menu,String icon,String title,Runnable click){
        LinearLayout row=group(true);row.setGravity(Gravity.CENTER_VERTICAL);
        button(row,title,0,14,click);row.addView(new Icon(icon,c[4],21),dp(39),FILL);
        TextView label=text(title,13.5f,c[4],true);label.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(label,new LinearLayout.LayoutParams(0,FILL,1));
        menu.addView(row,new LinearLayout.LayoutParams(FILL,Math.min(dp(44),Math.max(dp(31),getHeight()/5))));
    }
    private void details(TenorPage.Result item,String notice){details(item,notice,false);}
    private void details(TenorPage.Result item,String notice,boolean fromRecents){
        dismiss();sheet=new FrameLayout(getContext());sheet.setBackgroundColor(0x8f000000);
        sheet.setOnClickListener(view->dismiss());
        LinearLayout menu=group(true);menu.setGravity(Gravity.CENTER_VERTICAL);menu.setClickable(true);
        menu.setBackground(shape(c[1],19));menu.setPadding(dp(7),dp(7),dp(6),dp(7));
        large=new Cell(item,true);large.setBackground(shape(sticker?Color.WHITE:c[0],14));
        int edge=Math.min(dp(160),Math.min(Math.round(getWidth()*.4f),getHeight()-dp(35)));
        menu.addView(large,new LinearLayout.LayoutParams(Math.max(1,edge),Math.max(1,edge)));
        LinearLayout options=group(false);options.setPadding(dp(4),0,0,0);
        String format=TenorImages.format(sticker,host.mediaTypes());
        if(!notice.isEmpty()||format.isEmpty()){
            String label=notice.isEmpty()?"This app accepts links only":notice;
            TextView hint=text(label,12,c[5],false);hint.setSingleLine(false);hint.setMaxLines(2);
            options.addView(hint,new LinearLayout.LayoutParams(FILL,dp(34)));
        }else{
            String label=format.equals(TenorImages.PNG)?"Insert still PNG":sticker?"Insert sticker":"Insert GIF";
            action(options,sticker?"stickers":"gif",label,()->{dismiss();insert(item);});
        }
        boolean saved=history.starred(item);
        action(options,saved?"saved":"favourite",saved?"Unfavourite":"Add favourite",()->{
            history.change(item,true,!saved);
            dismiss();if(section==SAVED)load(SAVED,"");
            else announceForAccessibility(saved?"Removed from favourites":"Added to favourites");
        });
        action(options,"paste","Insert link",()->{
            if(host.insertMedia(item,null))complete(item);else details(item,"App refused the link");
        });
        if(section==RECENT||fromRecents)action(options,"trash","Remove recent",()->{
            history.change(item,false,false);dismiss();load(section,"");
        });
        menu.addView(options,new LinearLayout.LayoutParams(0,WRAP,1));
        LayoutParams lp=new LayoutParams(Math.min(dp(422),getWidth()-dp(16)),WRAP,Gravity.CENTER);
        sheet.addView(menu,lp);
        addView(sheet,new LayoutParams(FILL,FILL));scheduleVisible();
    }
    private void complete(TenorPage.Result item){
        if(!active())return;
        history.change(item,false,true);owner.closePanel();
    }
    private void insert(TenorPage.Result item){
        if(working||!active())return;
        working=true;
        message(bn?"প্রস্তুত হচ্ছে…":"Preparing "+(sticker?"sticker":"GIF")+"…",null);
        status.setBackgroundColor((c[0]&0xffffff)|0xde000000);
        status.setClickable(true);
        String[] types=host.mediaTypes();TenorClient http=client;
        int token=revision;
        transfer=actions.submit(()->{
            TenorImages.Attachment result=null;
            try{result=TenorImages.prepare(cfg.app,http,item,types);}
            catch(IOException|RuntimeException unavailable){/* Keep a link and retry action available. */}
            TenorImages.Attachment ready=result;
            ui.post(()->{
                if(!active()||token!=revision)return;
                working=false;status.setVisibility(GONE);status.setBackgroundColor(0);
                if(ready==null)details(item,"Couldn’t load this file");
                else if(host.insertMedia(item,ready))complete(item);
                else if(active())details(item,"App declined this format");
            });
        });
    }
}
