package io.jora.keyboard;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Maps Tenor's public search cards to the subset of the Gboard result model used by Jora. */
final class TenorPage {
    static final String HOME="https://tenor.com/";
    private static final Pattern MEDIA=Pattern.compile("media[0-9]?\\.tenor\\.com");
    private static final Pattern ITEM=Pattern.compile("/view/[^/?#\\\\]+-([0-9]{1,24})");
    private static final Pattern ENTITY=Pattern.compile("&(amp|quot|apos|nbsp|lt|gt|#[0-9]{1,7}|#x[0-9a-fA-F]{1,6});");
    final List<Result> items;
    final List<String> related;
    TenorPage(List<Result> cards,List<String> tags){
        items=Collections.unmodifiableList(cards);related=Collections.unmodifiableList(tags);
    }
    static final class Result {
        final String id,description,link,preview;
        final boolean sticker;
        final float aspect;
        Result(String id,String description,String link,String preview,boolean sticker,float aspect){
            this.id=id;this.description=description;this.link=link;this.preview=preview;
            this.sticker=sticker;this.aspect=aspect;
        }
        boolean valid(){
            if(!allowed(link,false)||!allowed(preview,true)||!link.startsWith(HOME+"view/")||
                    !link.endsWith("-"+id)||!id.matches("[0-9]{1,24}")||description.length()>320||
                    !(aspect>=.25f&&aspect<=4f))return false;
            String path=URI.create(preview).getPath().toLowerCase(Locale.ROOT);
            return path.endsWith(".gif")||path.endsWith(".webp")||path.endsWith(".png");
        }
        void write(DataOutput out)throws IOException{
            out.writeUTF(id);out.writeUTF(description);out.writeUTF(link);out.writeUTF(preview);
            out.writeBoolean(sticker);out.writeFloat(aspect);
        }
        static Result read(DataInput in)throws IOException{
            Result result=new Result(in.readUTF(),in.readUTF(),in.readUTF(),in.readUTF(),in.readBoolean(),in.readFloat());
            if(!result.valid())throw new IOException("Bad media entry");
            return result;
        }
    }
    static boolean allowed(String url,boolean media){
        if(url==null||url.length()>1600||url.indexOf('\\')>=0)return false;
        try{
            URI u=URI.create(url);
            String h=u.getHost();
            if(!"https".equals(u.getScheme())||h==null||!h.equals(u.getRawAuthority())||
                    u.getRawFragment()!=null||u.getRawUserInfo()!=null||u.getPort()!=-1)return false;
            return media?MEDIA.matcher(h).matches():"tenor.com".equals(h);
        }catch(IllegalArgumentException bad){return false;}
    }
    static String clean(String text){
        return text.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Z}]+"," ");
    }
    static String address(String query,boolean sticker){
        String term=clean(query);
        if(term.isEmpty()){
            if(!sticker)return HOME;
            term="trending";
        }
        try{
            String slug=URLEncoder.encode(term.replace(' ','-'),"UTF-8");
            return HOME+"search/"+slug+"-gifs"+(sticker?"?format=stickers":"?format=gifs");
        }catch(UnsupportedEncodingException impossible){throw new AssertionError(impossible);}
    }
    private static String unescape(String s){
        if(s.indexOf('&')<0)return s;
        Matcher m=ENTITY.matcher(s);StringBuilder b=new StringBuilder();int pos=0;
        while(m.find()){
            b.append(s,pos,m.start());pos=m.end();String name=m.group(1);
            switch(name){
                case "amp":b.append('&');break;
                case "quot":b.append('"');break;
                case "apos":b.append('\'');break;
                case "nbsp":b.append(' ');break;
                case "lt":b.append('<');break;
                case "gt":b.append('>');break;
                default:
                    int code=name.startsWith("#x")?Integer.parseInt(name.substring(2),16):Integer.parseInt(name.substring(1));
                    if(Character.isValidCodePoint(code)&&!(code>=0xd800&&code<=0xdfff))b.appendCodePoint(code);
            }
        }
        return b.append(s,pos,s.length()).toString();
    }
    private static String attr(String tag,String name){
        int p=tag.indexOf(" "+name+"=");
        if(p<0)return "";
        int from=p+name.length()+2;
        if(from>=tag.length())return "";
        char quote=tag.charAt(from);
        if(quote!='"'&&quote!='\'')return "";
        int end=tag.indexOf(quote,from+1);
        return end<0?"":unescape(tag.substring(from+1,end));
    }
    private static String tag(String card,String target){
        int i=card.indexOf("<"+target+" ");
        int j=i<0?-1:card.indexOf('>',i);
        return j<0?"":card.substring(i,j);
    }
    static TenorPage parse(String html,boolean stickers)throws IOException{
        TreeMap<Integer,Result> sorted=new TreeMap<>();
        LinkedHashSet<String> tags=new LinkedHashSet<>();
        int first=html.indexOf("<figure ");
        int stop=first<0?html.length():first;
        for(int i=0;tags.size()<14;){
            int next=html.indexOf("<a ",i);if(next<0||next>=stop)break;
            int end=html.indexOf('>',next);if(end<0)break;i=end+1;
            String h=attr(html.substring(next,end),"href");
            if(h.startsWith("/search/")&&h.endsWith("-gifs")&&h.length()>13&&h.length()<100){
                String label=h.substring(8,h.length()-5).replace('-',' ');
                try{label=URLDecoder.decode(label,"UTF-8");}catch(IllegalArgumentException bad){continue;}
                if(label.length()<=42&&!label.trim().isEmpty())tags.add(label);
            }
        }
        for(int i=first;i>=0&&sorted.size()<100;){
            int end=html.indexOf("</figure>",i+8);if(end<0)break;
            int start=i;i=html.indexOf("<figure ",end+9);
            if(end-start>24000)continue;
            String card=html.substring(start,end);
            String kind=attr(tag(card,"div"),"class");
            if(stickers?!kind.equals("Sticker"):!kind.equals("Gif")&&!kind.equals("Meme"))continue;
            String figure=tag(card,"figure"),img=tag(card,"img");
            String href=attr(tag(card,"a"),"href"),preview=attr(img,"src");
            Matcher id=ITEM.matcher(href);
            if(!id.matches())continue;
            String description=attr(img,"alt").replaceAll("\\p{Cc}"," ").trim();
            if(description.length()>320)description=description.substring(0,319)+"…";
            try{
                int index=Integer.parseInt(attr(figure,"data-index"));
                float ratio=Float.parseFloat(attr(figure,"data-width"))/Float.parseFloat(attr(figure,"data-height"));
                Result r=new Result(id.group(1),description,"https://tenor.com"+href,preview,stickers,
                        Math.max(.25f,Math.min(4,ratio)));
                if(index>=0&&r.valid())sorted.put(index,r);
            }catch(NumberFormatException badCard){/* Ignore an incomplete advertisement or card. */}
        }
        if(sorted.isEmpty()&&first<0&&!html.contains("No results")&&!html.contains("no results")&&
                !html.contains("NoResults")&&!html.contains("SearchPage"))throw new IOException("Tenor search unavailable");
        Map<String,Result> unique=new LinkedHashMap<>();
        for(Result r:sorted.values())unique.putIfAbsent(r.id,r);
        return new TenorPage(new ArrayList<>(unique.values()),new ArrayList<>(tags));
    }
    /** Read the publisher's full image reference, never guess CDN file names from the preview. */
    static String original(String detail,boolean sticker)throws IOException{
        if(sticker){
            // A sticker's share meta image is flattened onto an opaque background. The
            // displayed GIF preceding the related cards retains the transparent palette.
            int stop=detail.indexOf("<figure ");
            for(int p=0;(p=detail.indexOf("<img ",p))>=0&&(stop<0||p<stop);){
                int end=detail.indexOf('>',p);if(end<0)break;
                String image=detail.substring(p,end);p=end+1;
                String src=attr(image,"src");
                if(allowed(src,true)&&src.endsWith(".gif")&&"high".equals(attr(image,"fetchpriority")))return src;
            }
            throw new IOException("Transparent sticker unavailable");
        }
        for(int p=0;(p=detail.indexOf("<meta ",p))>=0;){
            int end=detail.indexOf('>',p);if(end<0)break;
            String meta=detail.substring(p,end);p=end+1;
            if("og:image".equals(attr(meta,"property"))||"contentUrl".equals(attr(meta,"itemprop"))){
                String src=attr(meta,"content");if(allowed(src,true))return src;
            }
        }
        throw new IOException("No full image in this Tenor result");
    }
}
