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
final class Mex3Mesh {
    static final String ROOT="models/formed/mega_extractor";
    static final String[] SOLID={"Housing","Apron","Backstop"}, FIELD={"Pour00","Pour01","Pour02","Pour03","Pour04","Pour05","Pour06","Pour07","Bath","Casting","Skin"}, METALS={"Armor","Alloy","Ceramic","Carbon","Liner","Seal","Gun","Steel","Nickel","Slate","Weather","Patina","Brass","Ochre","ID","Caution","Billet"};
    static final int FRAMES=561;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat,int ch){}
    final ArrayList<Solid> solids=new ArrayList<>();
    final ArrayList<Field> fields=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[3];final Matrix4f[] pose={new Matrix4f(),new Matrix4f(),new Matrix4f()};
    final float[][] colors=new float[25][4],weight=new float[11][4];final float[][][] authored=new float[11][561][4];
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("MEX-3 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Mex3Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("MEX-3".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "e72495629b50695ddc397ecb4182d85c2873d6d872c69f24b762a410681f5621".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==25,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<25;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<17;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        require(Objects.equals(ids.get("Pilot"),23),"pipe palette");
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
                    require(m>=0&&m<17,"solid material");solids.add(new Solid(mesh,g,m,first,count));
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
                    for(int i=0;i<FRAMES;i++){var row=rows==null?null:rows.get(i).getAsJsonArray();for(int k=0;k<width;k++)require(Math.abs(s.readFloat()-(rows==null?(k==3?1:0):num(row,k)))<.00001,"track mismatch");}}
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"rig scale");
            }
            require(s.read()==-1,"extra rigid payload");
        }
        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(631229);require(raw.length==631228,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        require(d.getAsJsonArray("anchors").size()==3&&d.getAsJsonArray("mounts").size()==5,"mount/anchor census");
        var ep=d.getAsJsonObject("effectParents");for(int g=0;g<11;g++){
            require(ep.get(FIELD[g]).getAsString().equals("Housing"),"optical parent");var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"keys");
            for(int i=0;i<FRAMES;i++){var a=keys.get(i).getAsJsonArray();require(a.size()==(g>=9?3:4),"channels");for(int k=0;k<a.size();k++)authored[g][i][k]=num(a,k);}
        }
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=16&&mat<=19&&nv>0&&nv<=32768&&nt>0&&nt<=32768,"field chunk");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),u=slice(a.getAsJsonArray("uv2"),nv*8,b),i=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()];
            require(delta.length==(g>=9?3:4),"field morph count");
            for(int k=0;k<delta.length;k++)delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);
            var mesh=ShmMesh.syphon(nv,nt*3,in,3);var dest=mesh.riftBytes();
            for(int v=0;v<nv;v++){
                for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+v*12+4*j));
                for(int j=0;j<2;j++)dest.putFloat(b.getFloat(u+v*8+4*j));
                for(int k=0;k<5;k++)for(int j=0;j<3;j++)dest.putFloat(k<delta.length?b.getFloat(delta[k]+v*12+4*j):0);}
            for(int k=0;k<nt*3;k++){int v=b.getInt(i+k*4);require(v>=0&&v<nv,"field triangle");dest.putInt(v);}
            dest.flip();fields.add(new Field(mesh,g,mat,0));triangles+=nt;
        }
        require(fields.size()==11&&triangles==12852,"missing field");
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }
    void sample(Matrix4f model,com.gtl.enhancedcore.common.mex.Mex3Clock clock,long now,float partial){
        float z=clock.gate(now,partial);pose[0].set(model);pose[1].set(model).translate(0,0,z);pose[2].set(model).translate(0,0,-z);
        for(int g=0;g<11;g++){float f=g>=9?clock.billet(now,partial):clock.frame(now,partial);
            int i=(int)f,j=Math.min(i+1,560);float h=f-i;
            for(int k=0;k<(g>=9?3:4);k++){float a=authored[g][i][k],w=a+(authored[g][j][k]-a)*h;
                if(g<9&&clock.state()==2){float sf=clock.source();int n=(int)sf;float v=authored[g][n][k];v+=(authored[g][Math.min(n+1,560)][k]-v)*(sf-n);
                    // Fade from the exact previous sample; don't ramp a partly-open jet UP at interruption.
                    float age=clock.age(now,partial),end=clock.cast()?500:220;
                    if(k<2){float base=authored[g][(int)end][k];w=base==0?0:w*v/base;}
                    else {float u=Math.min(1,age/12);w=v+(w-v)*u;}}
                weight[g][k]=w;}}
    }
}
