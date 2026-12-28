package io.jora.keyboard;

import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** A keyboard child, including its search, preview and action sheet. No activity or WebView. */
final class TenorPanel extends FrameLayout {
    private static final int FILL=-1,WRAP=-2,DISCOVER=0,RECENT=1,SAVED=2;
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private static final String[] EN={"Happy","Love","Thank you","Laughing","Hello","Yes","No","Good morning",
            "Happy birthday","Hug","Sorry","Excited","Facepalm","Wow","Good night","Sad","Angry","Cats"};
    private static final String[] BN={"ধন্যবাদ","হাসি","ভালোবাসা","শুভ সকাল","অভিনন্দন","শুভ জন্মদিন","হ্যালো",
            "খুশি","বাংলাদেশ","শুভ রাত্রি","দুঃখিত","রাগ","বৃষ্টি","মন খারাপ"};
    private final Board owner;
    private final Config cfg;
    private final Board.Host host;
    private final KeyArt art;
    private final int[] c;
    private final float density;
    private final boolean sticker,bn;
    private final String tabName;
    private final TenorHistory history;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final LinearLayout header,chips,columns,footer;
    private final HorizontalScrollView rail;
    private final ScrollView scroll;
    private final FrameLayout body;
    private final TextView status;
    private final ExecutorService actions=pool(2),previews=pool(3);
    private final List<Cell> tiles=new ArrayList<>();
    private final TenorClient.Source source;
    private TenorClient client;
    private List<TenorPage.Result> cards=Collections.emptyList();
    private List<String> reactions=Collections.emptyList(),related=Collections.emptyList();
    private String query;
    private int section,revision,cols,cellWidth;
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
        super(owner.getContext());this.owner=owner;this.cfg=cfg;this.art=art;this.sticker=sticker;this.host=host;
        this.query=query;this.source=source;this.bn=owner.bn;history=new TenorHistory(cfg.app);
        tabName=sticker?(bn?"স্টিকার":"Stickers"):"GIFs";
        density=getResources().getDisplayMetrics().density;c=Board.palette(cfg);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);setClickable(true);setBackgroundColor(c[0]);
        LinearLayout stack=group(false);addView(stack,new LayoutParams(FILL,FILL));
        header=group(true);header.setGravity(Gravity.CENTER_VERTICAL);
        stack.addView(header,new LinearLayout.LayoutParams(FILL,dp(44)));
        rail=new HorizontalScrollView(getContext());rail.setHorizontalScrollBarEnabled(false);
        rail.setOverScrollMode(OVER_SCROLL_NEVER);
        chips=group(true);chips.setGravity(Gravity.CENTER_VERTICAL);chips.setPadding(dp(5),0,dp(6),0);
        rail.addView(chips,new LayoutParams(WRAP,FILL));stack.addView(rail,new LinearLayout.LayoutParams(FILL,dp(39)));
        body=new FrameLayout(getContext());stack.addView(body,new LinearLayout.LayoutParams(FILL,0,1));
        scroll=new ScrollView(getContext());scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        columns=group(true);columns.setPadding(dp(3),dp(1),dp(3),dp(3));
        scroll.addView(columns,new LayoutParams(FILL,WRAP));body.addView(scroll,new LayoutParams(FILL,FILL));
        scroll.setOnScrollChangeListener((v,x,y,ox,oy)->scheduleVisible());
        status=text("",14,c[5],false);status.setMaxLines(3);status.setPadding(dp(16),0,dp(16),0);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status,new LayoutParams(FILL,FILL));
        footer=group(true);footer.setGravity(Gravity.CENTER_VERTICAL);
        stack.addView(footer,new LinearLayout.LayoutParams(FILL,dp(43)));
        navigation();bar();categories();message(bn?"লোড হচ্ছে…":"Loading "+tabName.toLowerCase(Locale.ROOT)+"…",null);
    }
    private int dp(float value){return Math.round(value*density);}
    private LinearLayout group(boolean horizontal){
        LinearLayout v=new LinearLayout(getContext());
        v.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);return v;
    }
    private GradientDrawable shape(int color,float radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private TextView text(String value,float size,int color,boolean bold){
        TextView v=new TextView(getContext());v.setText(value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_DIP,size);v.setTypeface(bold?MEDIUM:Typeface.DEFAULT);
        v.setIncludeFontPadding(false);v.setTextColor(color);v.setGravity(Gravity.CENTER);
        v.setMaxLines(1);v.setHorizontallyScrolling(false);v.setEllipsize(TextUtils.TruncateAt.END);
        v.setTextDirection(TEXT_DIRECTION_FIRST_STRONG_LTR);return v;
    }
    private void button(View v,String label,int background,int radius,Runnable onClick){
        v.setFocusable(true);v.setContentDescription(label);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf((c[4]&0xffffff)|0x26000000),
            shape(background,radius),shape(Color.WHITE,radius)));
        v.setOnClickListener(a->{if(active()){owner.clipFeedback(false);onClick.run();}});
    }
    private final class Icon extends View{
        final String symbol;final int tint,size;
        Icon(String key,int color,int unit){
            super(TenorPanel.this.getContext());symbol=key;tint=color;size=unit;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas canvas){
            art.draw(canvas,symbol,getWidth()/2f,getHeight()/2f,dp(size),tint);
        }
    }
    private View icon(String key,String title,boolean selected,Runnable action){
        Icon view=new Icon(key,c[selected?6:4],key.equals("gif")?25:22);
        button(view,title,selected?c[3]:0,20,action);
        view.setSelected(selected);view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);return view;
    }
    private void bar(){
        header.removeAllViews();
        header.addView(icon("back","Back",false,()->{if(!back())owner.closePanel();}),dp(43),FILL);
        String title=bn?(sticker?"স্টিকার খুঁজুন":"GIF খুঁজুন"):"Search "+tabName;
        LinearLayout search=group(true);search.setGravity(Gravity.CENTER_VERTICAL);
        button(search,title,c[1],22,()->owner.mediaSearch(sticker,query));
        search.addView(new Icon("search",c[5],20),dp(39),FILL);
        TextView prompt=text(query.isEmpty()?title:query,15,c[query.isEmpty()?5:4],false);
        prompt.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        search.addView(prompt,new LinearLayout.LayoutParams(0,FILL,1));
        if(!query.isEmpty())search.addView(icon("close","Clear search",false,()->load(DISCOVER,"")),dp(36),FILL);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,FILL,1);lp.setMargins(0,dp(4),0,dp(4));
        header.addView(search,lp);
        TextView wordmark=text("tenor",16,c[5],true);wordmark.setLetterSpacing(-.045f);
        wordmark.setContentDescription("Powered by Tenor");header.addView(wordmark,dp(60),FILL);
    }
    private void navigation(){
        String[] ids={"keyboard","smile","gif","stickers","del"};
        String[] titles={"Back to keyboard","Emoji","GIFs","Stickers","Backspace"};
        for(int i=0;i<ids.length;i++){
            int n=i;boolean selected=n==(sticker?3:2);
            FrameLayout slot=new FrameLayout(getContext());
            View action=icon(ids[i],titles[i],selected,()->{
                switch(n){
                    case 0:owner.closePanel();break;
                    case 1:owner.open("emoji");break;
                    case 2:case 3:
                        if(selected)scroll.smoothScrollTo(0,0);else owner.mediaBrowse(n==3,query);break;
                    case 4:owner.mediaDelete();break;
                }
            });
            slot.addView(action,new LayoutParams(dp(48),dp(34),Gravity.CENTER));
            footer.addView(slot,new LinearLayout.LayoutParams(0,FILL,1));
        }
    }
    private void chip(String label,boolean selected,Runnable tap){
        TextView v=text(label,13,c[selected?6:4],true);v.setMaxWidth(dp(168));v.setPadding(dp(13),0,dp(13),0);
        button(v,label,selected?c[3]:c[1],18,tap);v.setSelected(selected);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(WRAP,dp(30));lp.setMargins(dp(2),0,dp(2),0);
        chips.addView(v,lp);
    }
    private void categories(){
        chips.removeAllViews();
        chips.addView(icon("clock","Recent "+tabName,section==RECENT,()->load(RECENT,"")),dp(38),dp(32));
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
    private boolean active(){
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
        if(next!=DISCOVER){
            install(history.list(sticker,next==SAVED));
            if(cards.isEmpty())message(next==SAVED?(bn?"পছন্দের তালিকায় রাখতে চেপে ধরুন":"Hold a "+(sticker?"sticker":"GIF")+" to add it to favourites")
                    :(bn?"সাম্প্রতিক কিছু নেই":"Your recent "+tabName+" will appear here"),null);
            return;
        }
        int token=revision;TenorClient http=client;
        message(bn?"লোড হচ্ছে…":"Loading "+tabName.toLowerCase(Locale.ROOT)+"…",null);
        request=actions.submit(()->{
            try{
                TenorPage page=http.search(term,sticker);
                ui.post(()->{
                    if(!active()||token!=revision)return;
                    related=page.related;categories();install(page.items);
                    if(cards.isEmpty())message(bn?"কিছু পাওয়া যায়নি। অন্য কিছু খুঁজুন":"No matches. Try another search.",null);
                });
            }catch(IOException|RuntimeException problem){
                ui.post(()->{
                    if(active()&&token==revision)message(bn?"Tenor লোড হয়নি। আবার চেষ্টা করুন":"Couldn’t load Tenor. Tap to retry",
                            ()->load(DISCOVER,term));
                });
            }
        });
    }

    private void resetGrid(){
        for(Cell cell:tiles)cell.release();
        tiles.clear();cards=Collections.emptyList();columns.removeAllViews();scroll.scrollTo(0,0);
    }
    private void install(List<TenorPage.Result> results){
        resetGrid();cards=results;
        if(cards.isEmpty())return;
        status.setVisibility(GONE);
        if(getWidth()>0)arrange(getWidth());
    }
    private void arrange(int width){
        for(Cell cell:tiles)cell.release();
        tiles.clear();columns.removeAllViews();
        cols=Math.max(sticker?3:2,Math.min(sticker?8:5,width/dp(sticker?83:145)));
        cellWidth=Math.max(1,(width-dp(6))/cols);
        LinearLayout[] col=new LinearLayout[cols];
        int[] heights=new int[cols];
        for(int i=0;i<cols;i++){
            col[i]=group(false);
            columns.addView(col[i],new LinearLayout.LayoutParams(0,WRAP,1));
        }
        for(TenorPage.Result card:cards){
            int n=0;
            for(int i=1;i<cols;i++)if(heights[i]<heights[n])n=i;
            int edge=cellWidth-dp(4);
            int height=sticker?edge:Math.max(dp(75),Math.min(Math.min(dp(181),Math.round(edge*1.3f)),Math.round(edge/card.aspect)));
            Cell cell=new Cell(card,false);tiles.add(cell);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(FILL,height);
            lp.setMargins(dp(2),dp(2),dp(2),dp(2));col[n].addView(cell,lp);
            heights[n]+=height+dp(4);
        }
        scheduleVisible();
    }
    @Override protected void onMeasure(int wSpec,int hSpec){
        int h=MeasureSpec.getSize(hSpec);
        header.getLayoutParams().height=Math.min(h/4,dp(44));
        rail.getLayoutParams().height=Math.min(h/5,dp(39));
        footer.getLayoutParams().height=Math.min(h/5,dp(43));
        super.onMeasure(wSpec,hSpec);
    }
    @Override protected void onSizeChanged(int width,int height,int oldW,int oldH){
        super.onSizeChanged(width,height,oldW,oldH);
        if(width>0&&width!=oldW&&!cards.isEmpty())post(()->{if(active())arrange(getWidth());});
        else scheduleVisible();
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        super.onLayout(changed,l,t,r,b);
        if(changed||!tiles.isEmpty()&&tiles.get(0).getDrawable()==null)scheduleVisible();
    }
    private void scheduleVisible(){
        ui.removeCallbacks(checkVisibility);ui.post(checkVisibility);
    }
    private void visible(){
        if(!active()||client==null)return;
        int y=scroll.getScrollY(),bottom=y+scroll.getHeight();
        boolean show=getWindowVisibility()==VISIBLE&&isShown();
        for(Cell cell:tiles){
            int top=cell.getTop()+columns.getPaddingTop(),end=top+cell.getHeight();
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
        private boolean visible,failed;
        private Future<?> work;
        private int loadId;
        Cell(TenorPage.Result r,boolean big){
            super(TenorPanel.this.getContext());item=r;enlarged=big;
            setScaleType(sticker||big?ScaleType.FIT_CENTER:ScaleType.CENTER_CROP);
            if(sticker)setPadding(dp(5),dp(5),dp(5),dp(5));
            setBackground(shape(sticker?c[0]:c[1],9));
            setClipToOutline(true);
            if(Build.VERSION.SDK_INT<28)setLayerType(LAYER_TYPE_SOFTWARE,null);
            setContentDescription((sticker?"Sticker":"GIF")+(item.description.isEmpty()?"":" · "+item.description));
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
                owner.clipFeedback(true);details(item,"");return true;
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
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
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
            loadId++;if(work!=null)work.cancel(true);
            work=null;failed=false;animateVisible(false);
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
    private void details(TenorPage.Result item,String notice){
        dismiss();sheet=new FrameLayout(getContext());sheet.setBackgroundColor(0x8f000000);
        sheet.setOnClickListener(view->dismiss());
        LinearLayout menu=group(true);menu.setGravity(Gravity.CENTER_VERTICAL);menu.setClickable(true);
        menu.setBackground(shape(c[1],19));menu.setPadding(dp(7),dp(7),dp(6),dp(7));
        large=new Cell(item,true);large.setBackground(shape(c[0],14));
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
        if(section==RECENT)action(options,"trash","Remove recent",()->{
            history.change(item,false,false);dismiss();load(RECENT,"");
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
