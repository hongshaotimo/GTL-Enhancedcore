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
final class Mwm1Mesh {
    static final String ROOT="models/formed/mega_wiremill";
    static final String[] SOLID={"Housing","FeedDrum","PullDrum"},FIELD={"Heat","DieStatus1","DieStatus2"},METALS={"Steel", "Nickel", "Slate", "Graphite", "Enamel", "Bronze", "Gun", "Seal", "Iris", "Marine", "Ochre", "Copper", "Feed", "Alloy", "Oxide"};
    static final int FRAMES=401;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat){}
    final ArrayList<Solid> solids=new ArrayList<>();
    final ArrayList<Field> fields=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[3];final Matrix4f[] pose={new Matrix4f(),new Matrix4f(),new Matrix4f()};
    final float[][] colors=new float[18][4],weight=new float[3][3];final float[][][] authored=new float[3][401][3];
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("MWM-1 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Mwm1Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("MWM-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "4a1ea3e9062ddbef85089f5c2d723904efa1340da7a6c01524e46fe94d47316d".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==18,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<18;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<15;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        require(Objects.equals(ids.get("Pilot"),17),"pipe palette");
        for(var e:d.getAsJsonObject("emissive").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);
        }
        for(var e:d.getAsJsonObject("film").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);
        }
        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){
            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==3&&s.readUnsignedShort()==1&&s.readUnsignedShort()==2,"invalid SHM header");
            for(int g=0;g<3;g++){
                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);
                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;
                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){
                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;
                    require(m>=0&&m<15,"solid material");solids.add(new Solid(mesh,g,m,first,count));
                    for(int k=first;k<end;k++){int v=data.getInt(vertexBytes+k*4);require(v>=0&&v<nv&&(data.get(v*28+23)&255)==m,"bad SHM material");}
                }
                require(end==mesh.indexCount(),"unassigned physical triangles");
            }
            for(int g=0;g<2;g++){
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
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(1585025);require(raw.length==1585024,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        require(d.getAsJsonArray("anchors").size()==50&&d.getAsJsonArray("mounts").size()==38,"mount/anchor census");
        var ep=d.getAsJsonObject("effectParents");for(int g=0;g<3;g++){
            require(ep.get(FIELD[g]).getAsString().equals("Housing"),"optical parent");var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"keys");
            for(int i=0;i<FRAMES;i++){var a=keys.get(i).getAsJsonArray();require(a.size()==(g==0?3:1),"channels");for(int k=0;k<a.size();k++)authored[g][i][k]=num(a,k);}
        }
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=15&&mat<=17&&nv>0&&nv<=32768&&nt>0&&nt<=32768,"field chunk");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),u=slice(a.getAsJsonArray("uv2"),nv*8,b),i=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()];
            require(delta.length==(g==0?3:1),"field morph count");
            for(int k=0;k<delta.length;k++)delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);
            var mesh=ShmMesh.syphon(nv,nt*3,in,3);var dest=mesh.riftBytes();
            for(int v=0;v<nv;v++){
                for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+v*12+4*j));
                for(int j=0;j<2;j++)dest.putFloat(b.getFloat(u+v*8+4*j));
                for(int c=0;c<5;c++)for(int k=0;k<3;k++)dest.putFloat(c<delta.length?b.getFloat(delta[c]+v*12+k*4):0);
            }
            for(int k=0;k<nt*3;k++){int v=b.getInt(i+k*4);require(v>=0&&v<nv,"index");dest.putInt(v);}
            dest.flip();fields.add(new Field(mesh,g,mat));triangles+=nt;
        }
        require(fields.size()==4&&triangles==39456,"incomplete field");
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }
    void sample(Matrix4f model,com.gtl.enhancedcore.common.mwm.Mwm1Clock clock,long now,float partial){
        float phase=clock.angle(now,partial);pose[0].set(model);pose[1].set(model).translate(-46,0,1.6f).rotateY(phase);pose[2].set(model).translate(46,0,6.2f).rotateY(phase*4f);
        // The transported pattern takes five waves per inlet revolution, including through grade changes and braking.
        float frame=clock.frame(now,partial);int i=(int)frame,j=Math.min(i+1,400);float t=frame-i;
        for(int g=0;g<3;g++){float z=authored[g][i][0];z+=(authored[g][j][0]-z)*t;
          float from=clock.from(g);weight[g][0]=clock.drive()?from+(1-from)*z:from*z;}
        // The five moving bands reuse the authored cyclic morph keys. Re-index with the actual feed drum
        // phase, not the recipe start, so interrupted/restarted short jobs cannot jump the marks.
        double u=phase*(80/Math.PI)-80;u-=160*Math.floor(u/160);int k=(int)u;
        for(int c=1;c<=2;c++){float a=authored[0][120+k][c],b=authored[0][121+k][c];
          weight[0][c]=weight[0][0]*(a+(b-a)*(float)(u-k));}
    }
}