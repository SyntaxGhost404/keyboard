package io.jora.keyboard;

import android.util.AtomicFile;
import java.io.*;
import java.util.*;
import static io.jora.keyboard.DiscordApi.*;

/** Account-scoped snapshot. Empty servers stay in the cache so they can be skipped until stale. */
final class DiscordCatalogue {
    static final DiscordCatalogue EMPTY=new DiscordCatalogue(Collections.emptyList());
    private static final int FORMAT=0x4a444301;
    final List<Guild> servers;
    final Map<String,Face> byId;
    final int nonempty;
    DiscordCatalogue(Collection<Guild> groups){
        servers=Collections.unmodifiableList(new ArrayList<>(groups));
        int count=0;
        Map<String,Face> index=new HashMap<>();
        for(Guild group:servers){
            if(!group.faces.isEmpty())count++;
            for(Face face:group.faces)index.put(face.id,face);
        }
        nonempty=count;byId=Collections.unmodifiableMap(index);
    }
    String summary(){
        return byId.size()+" emoji · "+nonempty+(nonempty==1?" server":" servers");
    }
    List<Face> recent(String ids){
        List<Face> result=new ArrayList<>();
        for(String id:ids.split(",")){
            Face face=byId.get(id);
            if(face!=null)result.add(face);
        }
        return result;
    }
    static DiscordCatalogue load(AtomicFile file,String profile){
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(file.openRead()))){
            if(in.readInt()!=FORMAT||!profile.equals(in.readUTF()))return EMPTY;
            int n=in.readInt(),total=0;
            if(n<0||n>2200)return EMPTY;
            List<Guild> result=new ArrayList<>(n);
            for(int i=0;i<n;i++){
                String id=in.readUTF(),name=in.readUTF();
                long fetched=in.readLong();
                int size=in.readInt();total+=size;
                if(size<0||size>4000||total>400000)return EMPTY;
                List<Face> faces=new ArrayList<>(size);
                for(int j=0;j<size;j++)faces.add(new Face(in.readUTF(),in.readUTF(),in.readBoolean()));
                result.add(new Guild(id,name,fetched,faces));
            }
            if(in.read()!=-1)return EMPTY;
            return new DiscordCatalogue(result);
        }catch(IOException|IllegalArgumentException bad){return EMPTY;}
    }
    void save(AtomicFile file,String profile)throws IOException{
        FileOutputStream stream=file.startWrite();
        try{
            DataOutputStream out=new DataOutputStream(new BufferedOutputStream(stream));
            out.writeInt(FORMAT);out.writeUTF(profile);out.writeInt(servers.size());
            for(Guild guild:servers){
                out.writeUTF(guild.id);out.writeUTF(guild.name);out.writeLong(guild.fetched);
                out.writeInt(guild.faces.size());
                for(Face face:guild.faces){
                    out.writeUTF(face.id);out.writeUTF(face.name);out.writeBoolean(face.animated);
                }
            }
            out.flush();file.finishWrite(stream);
        }catch(IOException|RuntimeException failure){file.failWrite(stream);throw failure;}
    }
}
