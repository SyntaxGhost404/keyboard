package io.jora.keyboard;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.HttpsURLConnection;

/** The sole network transport in Jora. A picker owns its client and cancels it on dismissal.
 * Search fetches a first-party Tenor page. Only the visible cards are parsed. No WebView,
 * scripts, cookies, accounts, client credentials, referrers or background sync. */
final class TenorClient implements AutoCloseable {
    static final int MB=1024*1024, PAGE=2*MB, PREVIEW=3*MB, FULL=10*MB;
    static final long HOUR=3600000L, DAY=24*HOUR;
    private static final Object DISK=new Object();
    private static final AtomicLong EPOCH=new AtomicLong();
    private final long scope=EPOCH.get();
    private final File cache;
    private final String language;
    private final Set<HttpsURLConnection> live=new HashSet<>();
    private volatile boolean closed;
    interface Source {byte[] fetch(String address,boolean media,int limit,String language)throws IOException;}
    private final Source source;
    TenorClient(File dir,boolean bengali){this(dir,bengali,null);}
    TenorClient(File dir,boolean bengali,Source fixture){
        cache=new File(dir,"tenor_cache");
        language=bengali?"bn-BD,bn;q=0.9,en-GB;q=0.7":"en-GB,en;q=0.9";
        source=fixture==null?this::download:fixture;
    }
    private void check()throws InterruptedIOException{
        if(closed||scope!=EPOCH.get()||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    }
    @Override public void close(){
        closed=true;
        // Disconnect on a worker. Some Android TLS stacks block while shutting sockets down.
        HttpsURLConnection[] active;
        synchronized(live){active=live.toArray(new HttpsURLConnection[0]);live.clear();}
        if(active.length!=0)new Thread(()->{
            for(HttpsURLConnection c:active)try{c.disconnect();}catch(RuntimeException ignored){}
        },"Jora-Tenor-close").start();
    }
    private byte[] download(String url,boolean media,int limit,String locale)throws IOException{
        for(int hop=0;hop<=3;hop++){
            check();
            if(!TenorPage.allowed(url,media))throw new IOException("Unexpected Tenor host");
            HttpsURLConnection conn=(HttpsURLConnection)new URL(url).openConnection();
            conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);
            conn.setConnectTimeout(7000);conn.setReadTimeout(10000);
            conn.setRequestProperty("User-Agent","Jora/1.4 (Android; Tenor media picker)");
            conn.setRequestProperty("Accept",media?"image/gif,image/webp,image/png":"text/html");
            conn.setRequestProperty("Accept-Language",locale);
            conn.setRequestProperty("Accept-Encoding","gzip");
            synchronized(live){check();live.add(conn);}
            try{
                int code=conn.getResponseCode();
                if(code==301||code==302||code==303||code==307||code==308){
                    String location=conn.getHeaderField("Location");
                    if(location==null)throw new IOException("Missing Tenor redirect");
                    url=new URL(conn.getURL(),location).toString();
                    continue;
                }
                if(code!=200)throw new IOException("Tenor HTTP "+code);
                String type=conn.getContentType();
                if(type==null||!type.toLowerCase(Locale.ROOT).startsWith(media?"image/":"text/html"))
                    throw new IOException("Unexpected Tenor response");
                if(conn.getContentLengthLong()>limit)throw new IOException("Tenor file too large");
                try(InputStream body=conn.getInputStream();
                    InputStream input="gzip".equalsIgnoreCase(conn.getContentEncoding())?new GZIPInputStream(body):body){
                    return read(input,limit);
                }
            }finally{
                synchronized(live){live.remove(conn);}
                conn.disconnect();
            }
        }
        throw new IOException("Too many Tenor redirects");
    }
    private byte[] read(InputStream in,int max)throws IOException{
        byte[] buf=new byte[16384];ByteArrayOutputStream bytes=new ByteArrayOutputStream(32768);
        int n;
        while((n=in.read(buf))>=0){
            check();if(n>max-bytes.size())throw new IOException("Oversize response");
            bytes.write(buf,0,n);
        }
        return bytes.toByteArray();
    }
    private static String key(String url){
        try{
            byte[] hash=MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder name=new StringBuilder();
            for(byte b:hash)name.append(Integer.toHexString(256+(b&255)),1,3);
            return name.toString();
        }catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    private byte[] get(String url,boolean media,int limit,long ttl)throws IOException{
        check();
        if(!TenorPage.allowed(url,media))throw new IOException("Invalid Tenor URL");
        File file=new File(cache,key(media?url:language+"\n"+url)+(media?".img":".page"));
        long age=System.currentTimeMillis()-file.lastModified();
        if(age>=0&&age<ttl&&file.length()>0&&file.length()<=limit){
            try(FileInputStream in=new FileInputStream(file)){return read(in,limit);}
            catch(IOException missing){check();}
        }
        byte[] data=source.fetch(url,media,limit,language);
        check();
        if(data.length==0||data.length>limit||media&&mime(data)==null)throw new IOException("Invalid Tenor media");
        // Save images and result lists only. Discard tracking/page metadata after parsing.
        if(!media){
            String page=new String(data,StandardCharsets.UTF_8);
            if(url.startsWith(TenorPage.HOME+"view/")){
                if(!page.contains("<meta "))throw new IOException("Missing media");
                int related=page.indexOf("<figure ");if(related>0)page=page.substring(0,related);
            }else if(!page.contains("<figure "))return data;
            StringBuilder cards=new StringBuilder();
            // Cache only the public attributes consumed by the parser.
            for(int i=0;i<page.length();){
                int p=page.indexOf('<',i);if(p<0)break;
                int end=page.indexOf('>',p);if(end<0)break;
                i=end+1;
                if(i-p>4096)continue;
                if(page.startsWith("<figure ",p)||page.startsWith("</figure>",p)||
                        page.startsWith("<a ",p)||page.startsWith("<img ",p)||page.startsWith("<div ",p)||
                        page.startsWith("<meta ",p))cards.append(page,p,i);
            }
            data=cards.toString().getBytes(StandardCharsets.UTF_8);
        }
        store(file,data);
        return data;
    }
    private void store(File file,byte[] data){
        synchronized(DISK){
            if(closed||scope!=EPOCH.get()||Thread.currentThread().isInterrupted())return;
            if(!cache.isDirectory()&&!cache.mkdirs())return;
            File tmp=null;
            try{
                tmp=File.createTempFile("tenor-", ".tmp",cache);
                try(FileOutputStream out=new FileOutputStream(tmp)){out.write(data);}
                if(tmp.renameTo(file))trim();
            }catch(IOException unavailable){/* Insertion still works if the cache is full. */}
            finally{if(tmp!=null&&tmp.exists())tmp.delete();}
        }
    }
    private void trim(){
        File[] files=cache.listFiles();if(files==null)return;
        long now=System.currentTimeMillis(),total=0;
        for(File f:files){
            long age=now-f.lastModified();
            if(age<0||age>(f.getName().endsWith(".page")?DAY:7*DAY))f.delete();
            else total+=f.length();
        }
        if(total<=48L*MB&&files.length<=300)return;
        Arrays.sort(files,Comparator.comparingLong(File::lastModified));
        int count=files.length;
        for(File f:files){
            if(total<=40L*MB&&count<=250)break;
            long size=f.length();if(f.delete()){total-=size;count--;}
        }
    }
    static void clear(File root){
        EPOCH.incrementAndGet();
        synchronized(DISK){
            File[] files=new File(root,"tenor_cache").listFiles();
            if(files!=null)for(File f:files)f.delete();
        }
    }
    TenorPage search(String term,boolean sticker)throws IOException{
        if(term.length()>120)throw new IOException("Query too long");
        String address=TenorPage.address(term,sticker);
        byte[] data=get(address,false,PAGE,HOUR);
        return TenorPage.parse(new String(data,StandardCharsets.UTF_8),sticker);
    }
    byte[] preview(TenorPage.Result result)throws IOException{
        return get(result.preview,true,PREVIEW,7*DAY);
    }
    byte[] fullGif(TenorPage.Result result)throws IOException{
        if(!result.valid())throw new IOException("Invalid result");
        byte[] detail=get(result.link,false,PAGE,DAY);
        String media=TenorPage.original(new String(detail,StandardCharsets.UTF_8),result.sticker);
        byte[] data=get(media,true,FULL,7*DAY);
        if(!"image/gif".equals(mime(data)))throw new IOException("GIF unavailable");
        return data;
    }
    static String mime(byte[] data){
        if(data==null||data.length<16)return null;
        String head=new String(data,0,12,StandardCharsets.ISO_8859_1);
        if(head.startsWith("GIF89a")||head.startsWith("GIF87a"))return "image/gif";
        if(head.startsWith("RIFF")&&head.endsWith("WEBP"))return "image/webp";
        if(head.startsWith("\u0089PNG\r\n\u001a\n"))return "image/png";
        return null;
    }
}
