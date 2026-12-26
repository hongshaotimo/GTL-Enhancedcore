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

final class Coal1Mesh {

    static final String ROOT="models/formed/component_assembly_line";

    static final String[] SOLID={"Housing","Tube0","Sleeve0","Die0","Tube1","Sleeve1","Die1","Tube2","Sleeve2","Die2","Tube3","Sleeve3","Die3","Tube4","Sleeve4","Die4","Truck0","Jack0","Tine10","Tine20","Tine30","Truck1","Jack1","Tine11","Tine21","Tine31","Truck2","Jack2","Tine12","Tine22","Tine32","Truck3","Jack3","Tine13","Tine23","Tine33"},FIELD={"Stock0_0","Stock1_0","Stock2_0","Stock3_0","Stock4_0","Stock5_0","Stock0_1","Stock1_1","Stock2_1","Stock3_1","Stock4_1","Stock5_1","Stock0_2","Stock1_2","Stock2_2","Stock3_2","Stock4_2","Stock5_2","Stock0_3","Stock1_3","Stock2_3","Stock3_3","Stock4_3","Stock5_3","Meter0","Meter1","Meter2","Meter3","Meter4"},METALS={"Pearl","Ivory","Steel","Slate","Black","Dark","Marine","Alloy","Gold","Copper","Orange","Blue"};

    static final int FRAMES=1641;

    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}

    record Field(ShmMesh mesh,int group,int mat,int[] ch){}


    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();

    final ShmMesh[] bodies=new ShmMesh[36];

    final float[][][] positions=new float[35][FRAMES][3],rotations=new float[35][FRAMES][4],tracks=new float[29][FRAMES][20];

    final float[][][] weights=new float[1][29][20];final boolean[][] visible=new boolean[1][29],solidOn=new boolean[1][36];

    final int[] parents=new int[29]; final Matrix4f[][] pose=new Matrix4f[1][36];final float[][] colors=new float[16][4]; final boolean[][] modes=new boolean[4][29];

    

    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("COAL-1 "+msg);}

    private static float num(JsonArray a,int i) throws IOException {

        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;

    }

    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{

        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));

    }

    Coal1Mesh(MachineUpload<?> in) throws IOException {

        JsonObject d;

        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=MeshTimeline.read(r, FIELD, tracks, 29, null, false);}

        require("COAL-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20

             && "9dc9689ce7acc393f3da8451e4fc88ed1b971e142a561797d4b9efe1f483e934".equals(d.get("gridSha256").getAsString()),"mismatched revision");

        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==16,"material count");

        var ids=new HashMap<String,Integer>();

        for(int i=0;i<16;i++) ids.put(mats.get(i).getAsString(),i);

        for(int i=0;i<12;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");

        for(int k=0;k<29;k++){parents[k]=k<24?0:List.of(SOLID).indexOf(d.getAsJsonObject("effectParents").get(FIELD[k]).getAsString());require(parents[k]>=0,"unknown field parent");}
        for(var a:pose)for(int j=0;j<a.length;j++)a[j]=new Matrix4f();

        for(var e:d.getAsJsonObject("film").entrySet()){var a=e.getValue().getAsJsonArray();int id=ids.get(e.getKey());for(int k=0;k<3;k++)colors[id][k]=num(a.get(0).getAsJsonArray(),k);colors[id][3]=num(a,1);}

        for(var e:d.getAsJsonObject("emissive").entrySet()){

            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();

            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);

        }

        try(var s=PackedShm.openForUpload(open(in,".bin.gz"))){

            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==36&&s.readUnsignedShort()==1&&s.readUnsignedShort()==35,"invalid SHM header");

            for(int g=0;g<36;g++){

                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);

                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;

                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){

                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();

                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;

                    require(m>=0&&m<16,"fixture palette");solids.add(new Solid(mesh,g,m,first,count));

                }

                require(end==mesh.indexCount(),"unassigned physical triangles");

            }



            for(int g=0;g<35;g++){

                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"pump track");

                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);

                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);

                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");

            }

            require(s.read()==-1,"extra rigid payload");
            require(solids.stream().mapToInt(Solid::count).sum()==77168*3,"exact solid triangle census");
            for(var q:rotations)for(var a:q)require(Math.abs(a[0])+Math.abs(a[1])+Math.abs(a[2])+Math.abs(a[3]-1)<1e-5,"unexpected authored rotation");

        }

        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");
        var b = in.readField(open(in, ".field.gz"), 3852096);

        
        int triangles=0;

        for(var entry:f.getAsJsonArray("arrays")){

            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());

            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();

            require(g>=0&&mat>=0&&mat<16&&nv>0&&nv<=65536&&nt>0&&nt<=65536,"field segment");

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

               require(mat < 16, "unexpected translucent material");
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

        require(triangles==34224,"triangle census");

    }

    private static void floats(DataInputStream in,float[][] out)throws IOException{

        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}

    }

    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{

        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;

    }



    int parent(int g){return parents[g];}

    private static float lerp(float a,float b,float f){return a+(b-a)*f;}
    private static float interp(float[][] tr,int axis,float f){float x=Math.max(0,Math.min(FRAMES-1,f));int a=(int)x,b=Math.min(FRAMES-1,a+1);return lerp(tr[a][axis],tr[b][axis],x-a);}
    void sample(Matrix4f mv,com.gtl.enhancedcore.common.coal.Coal1Clock c,long t,float partial,boolean effects){
      pose[0][0].set(mv);
      for(int i=0;i<35;i++){float f=c.mechanicalFrame(i+1,t,partial);var a=positions[i];pose[0][i+1].set(mv).translate(interp(a,0,f),interp(a,1,f),interp(a,2,f));}
      for(int g=0;g<FIELD.length;g++){
       float f=g<24?c.stockFrame(FIELD[g].charAt(5)-'0',t,partial):c.mechanicalFrame(parents[g],t,partial);
       var w=weights[0][g];for(int k=0;k<w.length;k++)w[k]=f<0?0:interp(tracks[g],k,f);
       visible[0][g]=f>=0 && w[0]>1e-5f && (g<24||effects);
      }
    }
}
