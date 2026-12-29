package io.jora.keyboard;

import org.json.*;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.HttpsURLConnection;

/** Read-only Discord catalogue. API and CDN requests have separate credential boundaries. */
final class DiscordApi {
    static final String PACKAGE="com.discord";
    private static final String REST="https://discord.com/api/v10/";
    private static final String CDN="https://cdn.discordapp.com/emojis/";
    private static final Pattern SNOWFLAKE=Pattern.compile("[1-9][0-9]{0,19}");
    private static final Pattern EMOJI_LINK=Pattern.compile(Pattern.quote(CDN)+"[1-9][0-9]{0,19}\\.webp\\?size=48(?:&animated=true)?\\z");
    static boolean endsInLink(String text){return EMOJI_LINK.matcher(text).find();}
    private static final int MAX_JSON=4*1024*1024;
    private static final int PAGE=200;
    static boolean id(String value){return value!=null&&SNOWFLAKE.matcher(value).matches();}

    static final class Face {
        final String id,name;
        final boolean animated;
        Face(String id,String name,boolean animated){
            if(!id(id)||name==null||name.length()>128)throw new IllegalArgumentException("Invalid emoji");
            this.id=id;this.name=name.isEmpty()?id:name;this.animated=animated;
        }
        String link(){return CDN+id+".webp?size=48"+(animated?"&animated=true":"");}
        String label(){return ":"+name+":";}
        String preview(boolean legacy){
            // Android 8's Movie decoder can play GIFs but cannot decode animated WebP.
            return legacy&&animated?CDN+id+".gif?size=48":link();
        }
    }
    static final class Guild {
        final String id,name;
        final long fetched;
        final List<Face> faces;
        Guild(String id,String name,long fetched,List<Face> faces){
            if(!id(id)||name==null||name.isEmpty()||name.length()>256)throw new IllegalArgumentException("Invalid server");
            this.id=id;this.name=name;this.fetched=fetched;this.faces=Collections.unmodifiableList(faces);
        }
    }
    static final class Failure extends IOException {
        final int status;
        final long delay;
        Failure(int code,long millis){
            super("Discord HTTP "+code);status=code;delay=millis;
        }
    }
    interface Transport {byte[] get(String url,String authorization,int max)throws IOException;}
    private final Transport transport;
    DiscordApi(){this(DiscordApi::https);}
    DiscordApi(Transport transport){this.transport=transport;}

    // The field accepts pasted account tokens or a complete Bot / Bearer value.
    static String authorization(String input){
        if(input==null)return "";
        String s=input.trim();
        if(s.length()>=2&&s.startsWith("\"")&&s.endsWith("\""))s=s.substring(1,s.length()-1).trim();
        if(s.isEmpty()||s.length()>2048)return "";
        String prefix=s.regionMatches(true,0,"Bearer ",0,7)?"Bearer ":s.regionMatches(true,0,"Bot ",0,4)?"Bot ":"";
        String value=s.substring(prefix.length()).trim();
        return value.matches("[A-Za-z0-9._~+/=-]+")?prefix+value:"";
    }
    List<Guild> guilds(String auth)throws IOException{
        LinkedHashMap<String,Guild> groups=new LinkedHashMap<>();
        String after="";
        do{
            JSONArray page=json("users/@me/guilds?limit="+PAGE+(after.isEmpty()?"":"&after="+after),auth);
            if(page.length()>PAGE)throw new IOException("Invalid server page");
            String highest=after;
            try{
                for(int i=0;i<page.length();i++){
                    JSONObject g=page.getJSONObject(i);
                    String key=g.getString("id");
                    if(g.isNull("name"))throw new IOException("Missing server name");
                    Guild server=new Guild(key,g.getString("name"),0,Collections.emptyList());
                    groups.put(key,server);
                    if(key.length()>highest.length()||key.length()==highest.length()&&key.compareTo(highest)>0)
                        highest=key;
                }
            }catch(JSONException|IllegalArgumentException e){throw new IOException("Invalid server list");}
            if(page.length()<PAGE)break;
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(highest.equals(after)||groups.size()>2000)throw new IOException("Incomplete server list");
            after=highest;
        }while(true);
        return new ArrayList<>(groups.values());
    }
    List<Face> emojis(String auth,String guild)throws IOException{
        if(!id(guild))throw new IOException("Invalid server ID");
        JSONArray array=json("guilds/"+guild+"/emojis",auth);
        if(array.length()>4000)throw new IOException("Invalid emoji list");
        LinkedHashMap<String,Face> faces=new LinkedHashMap<>();
        try{
            for(int i=0;i<array.length();i++){
                JSONObject row=array.getJSONObject(i);
                String key=row.getString("id");
                String name=row.isNull("name")?key:row.getString("name");
                faces.put(key,new Face(key,name,row.optBoolean("animated",false)));
            }
        }catch(JSONException|IllegalArgumentException e){throw new IOException("Invalid emoji list");}
        return new ArrayList<>(faces.values());
    }
    private JSONArray json(String path,String auth)throws IOException{
        if(auth==null||auth.isEmpty())throw new Failure(401,0);
        byte[] bytes=transport.get(REST+path,auth,MAX_JSON);
        try{return new JSONArray(new String(bytes,StandardCharsets.UTF_8));}
        catch(JSONException bad){throw new IOException("Unreadable Discord response");}
    }
    byte[] image(Face face,boolean legacy)throws IOException{
        return transport.get(face.preview(legacy),null,1024*1024);
    }
    static long retryAfter(String header,String body){
        double seconds=0;
        if(header!=null)try{seconds=Double.parseDouble(header);}catch(NumberFormatException ignored){}
        if(!(seconds>0))try{seconds=new JSONObject(body).optDouble("retry_after",0);}catch(JSONException ignored){}
        if(!(seconds>0))seconds=60;
        return Math.max(1,(long)Math.ceil(Math.min(seconds,86400)*1000));
    }
    private static byte[] https(String url,String auth,int limit)throws IOException{
        boolean api=url.startsWith(REST);
        if((auth!=null)!=api||!api&&!url.startsWith(CDN))throw new IOException("Unexpected Discord request");
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
        HttpsURLConnection conn=(HttpsURLConnection)new URL(url).openConnection();
        try{
            conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);
            conn.setConnectTimeout(8000);conn.setReadTimeout(12000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent","Jora/1.4 (Android; +https://github.com/SyntaxGhost404/keyboard)");
            conn.setRequestProperty("Accept",api?"application/json":"image/webp,image/gif");
            conn.setRequestProperty("Accept-Encoding","gzip");
            if(api)conn.setRequestProperty("Authorization",auth);
            int status=conn.getResponseCode();
            if(status==429){
                String response="";
                try{
                    InputStream err=conn.getErrorStream();
                    if(err!=null)response=new String(read(err,conn.getContentEncoding(),8192),StandardCharsets.UTF_8);
                }catch(IOException ignored){}
                throw new Failure(status,retryAfter(conn.getHeaderField("Retry-After"),response));
            }
            if(status!=200)throw new Failure(status,0);
            return read(conn.getInputStream(),conn.getContentEncoding(),limit);
        }finally{conn.disconnect();}
    }
    private static byte[] read(InputStream raw,String encoding,int limit)throws IOException{
        try(InputStream stream=raw;
            InputStream in="gzip".equalsIgnoreCase(encoding)?new GZIPInputStream(stream):stream){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buf=new byte[8192];
            int n;
            while((n=in.read(buf))!=-1){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                if(out.size()>limit-n)throw new IOException("Oversize Discord response");
                out.write(buf,0,n);
            }
            return out.toByteArray();
        }
    }
}
