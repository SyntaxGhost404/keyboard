package io.jora.keyboard;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** No live requests in the default suite. Optional --live exercises the shipping HTTP and parsing code. */
public final class TenorTest {
    private static int checks;
    private static void check(boolean ok){if(!ok)throw new AssertionError("Check "+(checks+1));checks++;}
    private static String card(int n,String kind,String id,String host){
        return "<figure data-index=\""+n+"\" data-width=\"120\" data-height=\"160\"><a href=\"/view/sun-gif-"+id+
            "\"><div class=\""+kind+"\"><img alt=\"Rain &amp; sun &#x2600;\" src=\"https://"+host+"/sample/a."+
            (kind.equals("Sticker")?"webp":"gif")+"\"></div></a></figure>";
    }
    public static void main(String[] args)throws Exception{
        File tmp=Files.createTempDirectory("JoraTenor").toFile();
        try{
            if(args.length>0&&args[0].equals("--live")){
                for(boolean bengali:new boolean[]{false,true})try(TenorClient online=new TenorClient(tmp,bengali)){
                    for(boolean sticker:new boolean[]{false,true}){
                        String search=bengali?"ধন্যবাদ":"hello";
                        TenorPage page=online.search(search,sticker);
                        check(!page.items.isEmpty());
                        for(TenorPage.Result card:page.items)check(card.sticker==sticker&&card.valid());
                        TenorPage.Result top=page.items.get(0);
                        byte[] preview=online.preview(top),full=online.fullGif(top);
                        check(TenorClient.mime(preview)!=null&&"image/gif".equals(TenorClient.mime(full)));
                        System.out.println(search+(sticker?" stickers":" GIFs")+" · "+page.items.size()+
                                " results · preview "+TenorClient.mime(preview)+" · full "+full.length+" bytes");
                    }
                }
            }
            check(TenorPage.address("",false).equals("https://tenor.com/"));
            check(TenorPage.address("  Good   Morning!  ",true).equals("https://tenor.com/search/good-morning%21-gifs?format=stickers"));
            check(TenorPage.address("বাংলা",false).contains("%E0%A6%AC"));
            check(TenorPage.address("cats & dogs/🧡",false).contains("cats-%26-dogs%2F%F0%9F%A7%A1"));
            check(TenorPage.allowed("https://tenor.com/search/a-gifs?format=stickers",false));
            check(TenorPage.allowed("https://media1.tenor.com/m/a/b.gif",true));
            for(String invalid:new String[]{"file:///etc/hosts","http://media.tenor.com/x","https://tenor.com.evil.example/",
                    "https://foo@tenor.com/","https://media.tenor.com:444/","https://media.tenor.com\\@example.org/",
                    "data:text/plain,sun","https://media0.tenor.com.bad.invalid/","https://localhost/","https://127.0.0.1/",
                    "https://tenor.com:443/","https://media.tenor.com/a#evil"}){
                check(!TenorPage.allowed(invalid,true)&&!TenorPage.allowed(invalid,false));
            }
            String host="media.tenor.com";
            String html="<a href=\"/search/good-morning-gifs\">good morning</a>"+card(5,"Gif","2",host)+
                    card(2,"Sticker","3",host)+card(1,"Meme","18446744073709551614",host)+
                    card(3,"Gif","4","localhost")+card(4,"Gif","2",host)+card(6,"Other","6",host);
            TenorPage p=TenorPage.parse(html,false);
            check(p.items.size()==2&&p.items.get(0).id.equals("18446744073709551614"));
            check(p.items.get(0).description.equals("Rain & sun ☀"));
            check(p.items.get(0).aspect==.75f&&p.related.equals(Collections.singletonList("good morning")));
            check(TenorPage.parse(html,true).items.size()==1&&TenorPage.parse(html,true).items.get(0).sticker);
            String meta="<meta property=\"og:image\" content=\"https://media1.tenor.com/m/abc/default.gif\">"+
                "<img src=\"https://media.tenor.com/abc/transparent.gif\" fetchpriority=\"high\">";
            check(TenorPage.original(meta,false).endsWith("default.gif"));
            check(TenorPage.original(meta,true).endsWith("transparent.gif"));
            try{TenorPage.original("<meta property=\"og:image\" content=\"https://example.org/test.gif\">",false);
                throw new AssertionError("Foreign media accepted");}catch(IOException expected){checks++;}
            check(TenorClient.mime(html.getBytes(StandardCharsets.UTF_8))==null);
            AtomicInteger calls=new AtomicInteger();
            TenorClient c=new TenorClient(tmp,true,(url,isMedia,limit,language)->{
                calls.incrementAndGet();check(language.startsWith("bn-BD"));
                if(isMedia)return "GIF89a1234567890".getBytes(StandardCharsets.UTF_8);
                return (url.contains("/view/")?meta:html).getBytes(StandardCharsets.UTF_8);
            });
            TenorPage.Result item=c.search("test",true).items.get(0);
            c.search("test",true);check(calls.get()==1);
            check("image/gif".equals(TenorClient.mime(c.fullGif(item))));
            c.fullGif(item);check(calls.get()==3);
            c.close();
            try{c.search("test",true);throw new AssertionError("Closed picker fetched");}catch(InterruptedIOException expected){checks++;}
            System.out.println("Tenor checks passed · "+checks);
        }finally{TenorClient.clear(tmp);new File(tmp,"tenor_cache").delete();tmp.delete();}
    }
}
