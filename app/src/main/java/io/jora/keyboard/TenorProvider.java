package io.jora.keyboard;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/** Exposes only a selected file via an IME read grant. The search cache is never a provider root. */
public final class TenorProvider extends ContentProvider {
    private static final String AUTHORITY="io.jora.keyboard.tenor";
    private static final Pattern NAME=Pattern.compile("[0-9a-f]{32}\\.(gif|webp|png)");
    private static final long KEEP=TenorClient.DAY;
    private static final String[] DEFAULT={OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
    private static File root(Context ctx){return new File(ctx.getCacheDir(),"tenor_out");}
    static synchronized Uri stage(Context ctx,byte[] bytes)throws IOException{
        String mime=TenorClient.mime(bytes);
        if(mime==null||bytes.length>TenorClient.FULL)throw new IOException("Invalid media");
        File dir=root(ctx);
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("No storage for media");
        File[] files=dir.listFiles();
        long total=bytes.length;
        if(files!=null){
            Arrays.sort(files,Comparator.comparingLong(File::lastModified).reversed());
            long now=System.currentTimeMillis();
            for(int i=0;i<files.length;i++){
                File item=files[i];long size=item.length();
                if(i>=39||total+size>64L*TenorClient.MB||now-item.lastModified()>KEEP)item.delete();
                else total+=size;
            }
        }
        String name=UUID.randomUUID().toString().replace("-","")+"."+mime.substring(6);
        File dest=new File(dir,name);
        try(FileOutputStream out=new FileOutputStream(dest)){out.write(bytes);}
        catch(IOException e){dest.delete();throw e;}
        return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(name).build();
    }
    static void clear(Context ctx){
        File[] files=root(ctx).listFiles();
        if(files!=null)for(File item:files)item.delete();
    }
    private static String name(Uri uri){
        if(!"content".equals(uri.getScheme())||!AUTHORITY.equals(uri.getEncodedAuthority())||
                uri.getEncodedQuery()!=null||uri.getEncodedFragment()!=null)return null;
        String path=uri.getEncodedPath();
        if(path==null||!path.startsWith("/")||!NAME.matcher(path.substring(1)).matches())return null;
        return path.substring(1);
    }
    private File resolve(Uri uri){
        String n=name(uri);if(n==null)return null;
        File file=new File(root(getContext()),n);
        long age=System.currentTimeMillis()-file.lastModified();
        return file.isFile()&&age>=0&&age<=KEEP?file:null;
    }
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri uri){
        String n=name(uri);return n==null?null:"image/"+n.substring(n.lastIndexOf('.')+1);
    }
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        File file=resolve(uri);
        if(!"r".equals(mode)||file==null)throw new FileNotFoundException("Invalid or expired Tenor attachment");
        return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order){
        String[] columns=projection==null?DEFAULT:projection;
        MatrixCursor c=new MatrixCursor(columns,1);
        File file=resolve(uri);if(file==null)return c;
        MatrixCursor.RowBuilder row=c.newRow();
        for(String col:columns){
            if(OpenableColumns.DISPLAY_NAME.equals(col))row.add("Tenor-"+file.getName());
            else if(OpenableColumns.SIZE.equals(col))row.add(file.length());
            else row.add(null);
        }
        return c;
    }
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
