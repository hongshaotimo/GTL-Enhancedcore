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
final class Ct1Mesh {
    static final String ROOT="models/formed/cooling_tower";
    static final String[] SOLID={"Housing","Intake","Exhaust"},FIELD={"Pool","Spray","Splash","Mist00","Mist01","Mist02","Mist03","Mist04","Mist05","Mist06","Mist07","Mist08","Mist09","Mist10","Mist11","Mist12","Mist13","Mist14","Mist15"}, METALS={"Glaze","Blade","Ash","Seal","Iron","Sea","Copper","Line","Plate"};
    static final int FRAMES=561;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat,int ch){}
    final ArrayList<Solid> solids=new ArrayList<>();
    final ArrayList<Field> fields=new ArrayList<>();
    final float[][][] centers=new float[19][5][3]; final int[] order=new int[19]; final float[] depth=new float[19];
    final ShmMesh[] bodies=new ShmMesh[3];final Matrix4f[] pose={new Matrix4f(),new Matrix4f(),new Matrix4f()};
    final float[][] colors=new float[14][4],weight=new float[19][4];final float[][][] authored=new float[19][561][4];
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("CT-1 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Ct1Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("CT-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "8562b79736a1a9faf1c7e3e3934095ac7347675ff563c17c3aa67642f0352b56".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==14,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<14;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<9;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        require(Objects.equals(ids.get("Guide"),9),"pipe palette");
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
                    require(m>=0&&m<=9,"solid material");solids.add(new Solid(mesh,g,m,first,count));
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
                    for(int i=0;i<FRAMES;i++){var row=rows==null?null:rows.get(i).getAsJsonArray();for(int k=0;k<width;k++){float v=s.readFloat(); if(rows!=null)require(Math.abs(v-num(row,k))<.00002,"translation");else require(Float.isFinite(v),"quaternion");}}}
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"rig scale");
            }
            require(s.read()==-1,"extra rigid payload");
        }
        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(1118953);require(raw.length==1118952,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        require(d.getAsJsonArray("anchors").size()==28&&d.getAsJsonArray("mounts").size()==12,"mount/anchor census");
        var ep=d.getAsJsonObject("effectParents");for(int g=0;g<19;g++){
            require(ep.get(FIELD[g]).getAsString().equals("Housing"),"optical parent");var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"keys");
            for(int i=0;i<FRAMES;i++){var a=keys.get(i).getAsJsonArray();require(a.size()==(g==1?4:3),"channels");for(int k=0;k<a.size();k++)authored[g][i][k]=num(a,k);}
        }
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=10&&mat<=13&&nv>0&&nv<=32768&&nt>0&&nt<=32768,"field chunk");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),u=slice(a.getAsJsonArray("uv2"),nv*8,b),i=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()];
            require(delta.length==(g==1?4:3),"field morph count");
            for(int k=0;k<delta.length;k++)delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);
            for(int v=0;v<nv;v++)for(int j=0;j<3;j++){centers[g][0][j]+=b.getFloat(p+v*12+4*j)/nv;for(int k=0;k<delta.length;k++)centers[g][k+1][j]+=b.getFloat(delta[k]+v*12+4*j)/nv;}
            var mesh=ShmMesh.syphon(nv,nt*3,in,3);var dest=mesh.riftBytes();
            for(int v=0;v<nv;v++){
                for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+v*12+4*j));
                for(int j=0;j<2;j++)dest.putFloat(b.getFloat(u+v*8+4*j));
                for(int k=0;k<5;k++)for(int j=0;j<3;j++)dest.putFloat(k<delta.length?b.getFloat(delta[k]+v*12+4*j):0);}
            for(int k=0;k<nt*3;k++){int v=b.getInt(i+k*4);require(v>=0&&v<nv,"field triangle");dest.putInt(v);}
            dest.flip();fields.add(new Field(mesh,g,mat,0));triangles+=nt;
        }
        require(fields.size()==19&&triangles==24288,"missing field");
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }
    void sample(Matrix4f model,com.gtl.enhancedcore.common.ct.Ct1Clock clock,long now,float partial){
        float ang=clock.angle(now,partial);pose[0].set(model);pose[1].set(model).translate(0,113.5f,0).rotateY(ang);pose[2].set(model).translate(0,129.5f,0).rotateY(-ang);
        float f=clock.frame(now,partial);int i=(int)f,j=Math.min(i+1,560);float h=f-i;
        for(int g=0;g<19;g++){
            for(int k=0;k<4;k++){float a=authored[g][i][k],w=a+(authored[g][j][k]-a)*h;
                if(clock.state()==com.gtl.enhancedcore.common.ct.Ct1Clock.DRAIN){float sf=clock.source();int n=(int)sf;float from=authored[g][n][k];from+=(authored[g][Math.min(n+1,560)][k]-from)*(sf-n);
                    float elapsed=clock.age(now,partial);float factor=Math.max(0,1-elapsed/(g<3?8f:18f));w+=(from-authored[g][clock.cast()?500:220][k])*factor;}
                weight[g][k]=Math.max(0f,Math.min(1f,w));}
            float[] c=centers[g][0];float x=c[0],y=c[1],z=c[2];for(int k=0;k<4;k++){float[] d=centers[g][k+1];float w=weight[g][k];x+=w*d[0];y+=w*d[1];z+=w*d[2];}
            depth[g]=model.m02()*x+model.m12()*y+model.m22()*z+model.m32();order[g]=g;
            for(int q=g;q>0&&depth[order[q-1]]>depth[g];q--){order[q]=order[q-1];order[q-1]=g;}
        }
    }
}
