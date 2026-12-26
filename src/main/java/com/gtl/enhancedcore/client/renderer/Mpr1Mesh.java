package com.gtl.enhancedcore.client.renderer;

import com.google.gson.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Original SHM1 geometry/tracks and authored optical morph targets. No GL calls on the decoder. */
final class Mpr1Mesh {
    static final String ROOT="models/formed/mega_presser";
    static final String[] SOLID={"Housing","Ram"},FIELD={"Billet","Load","Entry","Delivery"},METALS={"Steel","Nickel","Slate","Graphite","Enamel","Bronze","Gun","Seal","Iris","Marine","Ochre","Ember","Red","Chrome","Copper","Feed","Alloy","Oxide"};
    static final int FRAMES=401;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat,int ch){}
    final ArrayList<Solid> solids=new ArrayList<>();
    final ArrayList<Field> fields=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[2];final Matrix4f[] pose={new Matrix4f(),new Matrix4f()};
    final float[][] colors=new float[25][4],weight=new float[4][9];final float[][][] authored=new float[4][401][9];
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("MPR-1 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Mpr1Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("MPR-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "ceef71a1db7a6101dc796d4b3d933b0536db6b0080aa5b2e3db702bd6ce44e0f".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==25,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<25;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<18;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        require(Objects.equals(ids.get("Pilot"),24),"pipe palette");
        for(var e:d.getAsJsonObject("emissive").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);
        }
        for(var e:d.getAsJsonObject("film").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);
        }
        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){
            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==2&&s.readUnsignedShort()==1&&s.readUnsignedShort()==1,"invalid SHM header");
            for(int g=0;g<2;g++){
                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);
                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;
                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){
                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;
                    require(m>=0&&m<18,"solid material");solids.add(new Solid(mesh,g,m,first,count));
                    for(int k=first;k<end;k++){int v=data.getInt(vertexBytes+k*4);require(v>=0&&v<nv&&(data.get(v*28+23)&255)==m,"bad SHM material");}
                }
                require(end==mesh.indexCount(),"unassigned physical triangles");
            }
            for(int g=0;g<1;g++){
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"rig link");
                var tr=d.getAsJsonObject("tracks").getAsJsonObject(SOLID[g+1]);
                for(String kind:new String[]{"translation","rotation"}){
                    int width=kind.equals("translation")?3:4;
                    require(s.readUnsignedShort()==FRAMES,"keys");var rows=tr.getAsJsonArray(kind);
                    for(int i=0;i<FRAMES;i++){var row=rows.get(i).getAsJsonArray();for(int k=0;k<width;k++)require(Math.abs(s.readFloat()-num(row,k))<.00001,"track mismatch");}}
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"rig scale");
            }
            require(s.read()==-1,"extra rigid payload");
        }
        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(69937);require(raw.length==69936,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        require(d.getAsJsonArray("anchors").size()==8&&d.getAsJsonArray("mounts").size()==23,"mount/anchor census");
        var ep=d.getAsJsonObject("effectParents");for(int g=0;g<4;g++){
            require(ep.get(FIELD[g]).getAsString().equals("Housing"),"optical parent");var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"keys");
            for(int i=0;i<FRAMES;i++){var a=keys.get(i).getAsJsonArray();require(a.size()==(g==0?3:9),"channels");for(int k=0;k<a.size();k++)authored[g][i][k]=num(a,k);}
        }
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=18&&mat<=24&&nv>0&&nv<=32768&&nt>0&&nt<=32768,"field chunk");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),u=slice(a.getAsJsonArray("uv2"),nv*8,b),i=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()];
            require(delta.length==(g==0?3:9),"field morph count");
            for(int k=0;k<delta.length;k++)delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);
            int[] bins=new int[nt];int nch=g==0?1:9;
            for(int tri=0;tri<nt;tri++){int channel=-1;
              for(int w=0;w<3;w++){int v=b.getInt(i+(tri*3+w)*4);require(v>=0&&v<nv,"field index");
                if(g==0)continue;
                for(int h=0;h<delta.length;h++){int off=delta[h]+v*12;
                  boolean active=b.getFloat(off)!=0||b.getFloat(off+4)!=0||b.getFloat(off+8)!=0;
                  if(active){require(channel<0||channel==h,"one indicator triangle spans channels");channel=h;}}}
              require(g==0||channel>=0,"unbound indicator");bins[tri]=g==0?0:channel;}
            for(int h=0;h<nch;h++){int nn=0;for(int val:bins)if(val==h)nn++;if(nn==0)continue;
              // Split indicators by their one live morph. Remap only used vertices.
              int[] map=new int[nv],back=new int[nv];Arrays.fill(map,-1);int count=0;
              for(int k=0;k<nt*3;k++)if(bins[k/3]==h){int v=b.getInt(i+k*4);if(map[v]==-1){back[count]=v;map[v]=count++;}}
              var mesh=ShmMesh.syphon(count,3*nn,in,3);var dest=mesh.riftBytes();
              for(int rr=0;rr<count;rr++){int v=back[rr];
                for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+v*12+4*j));
                for(int j=0;j<2;j++)dest.putFloat(b.getFloat(u+v*8+4*j));
                for(int c=0;c<5;c++)for(int j=0;j<3;j++){int idx=(g==0&&c<3)?c:(g!=0&&c==0)?h:-1;
                  dest.putFloat(idx<0?0:b.getFloat(delta[idx]+v*12+4*j));}}
              for(int k=0;k<nt*3;k++)if(bins[k/3]==h)dest.putInt(map[b.getInt(i+k*4)]);
              dest.flip();fields.add(new Field(mesh,g,mat,g==0?-1:h));triangles+=nn;}
        }
        require(fields.size()==41&&triangles==420,"missing optical geometry");
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }
    void sample(Matrix4f model,com.gtl.enhancedcore.common.mpr.Mpr1Clock clock,long now,float partial){
        pose[0].set(model);pose[1].set(model).translate(0,clock.ram(now,partial),0);
        float frame=clock.frame(now,partial);int i=(int)frame,j=Math.min(i+1,400);float f=frame-i;
        for(int g=0;g<4;g++)for(int k=0;k<(g==0?3:9);k++){float a=authored[g][i][k];weight[g][k]=a+(authored[g][j][k]-a)*f;}
    }
}
