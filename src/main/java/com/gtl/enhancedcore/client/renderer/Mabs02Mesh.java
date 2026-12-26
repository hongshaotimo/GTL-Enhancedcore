package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.PackedShm;

import com.google.gson.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Original SHM1 geometry/tracks and authored optical morph targets. No GL calls on the decoder. */
final class Mabs02Mesh {
    static final String ROOT="models/formed/mega_alloy_blast_smelter";
    static final String[] SOLID={"Housing","VesselE","VesselW","Shuttle"},FIELD={"JetW","WestHeat0","WestHeat1","JetE","EastHeat0","EastHeat1","Blend","Union","IngotBronze"},METALS={"Gun","Nickel","Steel","Enamel","Seal","Bronze","Copper","Carbon","Brick","Red","Ochre","Brass"};
    static final int FRAMES=641;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat,int[] ch){}
    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[4];
    final float[][][] positions=new float[3][FRAMES][3],rotations=new float[3][FRAMES][4],tracks=new float[9][FRAMES][10];
    final float[][][] weights=new float[1][9][10];final boolean[][] visible=new boolean[1][9];
    final Matrix4f[][] pose=new Matrix4f[1][4];final float[][] colors=new float[19][4];
    
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("MABS-02 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Mabs02Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=MeshTimeline.read(r, FIELD, tracks, 9, null, false);}
        require("MABS-02".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "03b9ad0a8d29bfb85a7d4ef20d96de0f9f9fa0f2e2dc953e9e74336ee23ccb3b".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==19,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<19;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<12;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        for(int k=0;k<9;k++){String parent=d.getAsJsonObject("effectParents").get(FIELD[k]).getAsString();require(parent.equals("Housing"),"field parent");}
        for(var a:pose)for(int j=0;j<a.length;j++)a[j]=new Matrix4f();
        for(var e:d.getAsJsonObject("film").entrySet()){var a=e.getValue().getAsJsonArray();int id=ids.get(e.getKey());for(int k=0;k<3;k++)colors[id][k]=num(a.get(0).getAsJsonArray(),k);colors[id][3]=num(a,1);}
        for(var e:d.getAsJsonObject("emissive").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);
        }
        try(var s=PackedShm.openForUpload(open(in,".bin.gz"))){
            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==4&&s.readUnsignedShort()==1&&s.readUnsignedShort()==3,"invalid SHM header");
            for(int g=0;g<4;g++){
                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);
                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;
                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){
                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;
                    require(m>=0&&m<19,"solid palette");solids.add(new Solid(mesh,g,m,first,count));
                }
                require(end==mesh.indexCount(),"unassigned physical triangles");
            }

            for(int g=0;g<3;g++){
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"actuator track");
                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);
                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");
            }
            require(s.read()==-1,"extra rigid payload");
        }
        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");
        var b = in.readField(open(in, ".field.gz"), 970240);
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=0&&mat<19&&nv>0&&nv<=65536&&nt>0&&nt<=65536,"field segment");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),uv=slice(a.getAsJsonArray("uv2"),nv*8,b),idx=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()],mask=new int[nv];
            require(delta.length==ft.getAsJsonObject(FIELD[g]).getAsJsonArray("channels").size(),"morph count");
            for(int k=0;k<delta.length;k++){delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);for(int v=0;v<nv;v++){int off=delta[k]+v*12;
              if(b.getFloat(off)!=0||b.getFloat(off+4)!=0||b.getFloat(off+8)!=0)mask[v]|=1<<k;}}
            var batches = in.batches();
            batches.split(b, idx, nt, mask, -1);
            for (int partIndex = 0; partIndex < batches.size(); partIndex++) {
               var ts = batches.part(partIndex);
               int[] ch = ts.channels();
               var vs = batches.vertices(b, idx, ts);
               var mesh=ShmMesh.aep(vs.size(),ts.size()*3,in);var dest=mesh.riftBytes();
               for (int vertexIndex = 0; vertexIndex < vs.size(); vertexIndex++) {
                 int v = vs.at(vertexIndex);
                 for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+12*v+4*j));for(int j=0;j<2;j++)dest.putFloat(b.getFloat(uv+8*v+4*j));
                 for(int k=0;k<6;k++)for(int j=0;j<3;j++)dest.putFloat(k<ch.length?b.getFloat(delta[ch[k]]+12*v+4*j):0);
                 for(int j=0;j<3;j++)dest.putFloat(j==1?1f:0f);}
               for (int triIndex = 0; triIndex < ts.size(); triIndex++) {
                  int tri = ts.triangle(triIndex);
                  for (int j = 0; j < 3; j++) {
                     int vertex = b.getInt(idx + 4 * (3 * tri + j));
                     dest.putInt(vs.get(vertex));
                  }
               }
               dest.flip();fields.add(new Field(mesh,g,mat,ch));triangles+=ts.size();
            }
        }
        require(triangles==3904,"triangle census");
    }
    private static void floats(DataInputStream in,float[][] out)throws IOException{
        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"actuator transform");}
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }

    int parent(int g){return 0;}
    void sample(Matrix4f mv,com.gtl.enhancedcore.common.mabs.Mabs02Clock c,long t,float partial,boolean effects){
      float f=c.frame(t,partial);int a=(int)f,b=Math.min(FRAMES-1,a+1);float u=f-a;
      pose[0][0].set(mv);pose[0][1].set(mv).translate(16,19,0).rotateZ(c.disp(0,t,partial));pose[0][2].set(mv).translate(-16,19,0).rotateZ(c.disp(1,t,partial));pose[0][3].set(mv).translate(0,0,c.disp(2,t,partial));
      for(int g=0;g<FIELD.length;g++){float[] w=weights[0][g];boolean heat=g==1||g==2||g==4||g==5;boolean jet=g==0||g==3;boolean any=false;float age=c.age(t,partial);
       for(int k=0;k<w.length;k++){float x=tracks[g][a][k]+(tracks[g][b][k]-tracks[g][a][k])*u;
        if(c.state()==2){if(g==8)x=0;else if(jet && k<8)x*=1-Math.max(0f,Math.min(1f,(age-k*0.8f)/3f));else x*=1-Math.min(1f,age/12f);}
        w[k]=x;if((jet?k<8:k==0)&&Math.abs(x)>1e-6f)any=true;}
       if(heat){float angle=c.disp(g<=2?1:0,t,partial);float h=w[2];w[0]=(float)Math.cos(angle);w[1]=(float)Math.abs(Math.sin(angle));w[3]=h*w[0];w[4]=h*w[1];any=h>.0001f;}
       visible[0][g]=c.state()!=0&&any&&(effects||g==8)&&(g!=8||c.mode()==1);}
    }
}
