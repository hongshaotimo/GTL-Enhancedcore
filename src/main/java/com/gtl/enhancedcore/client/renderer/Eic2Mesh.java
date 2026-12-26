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

final class Eic2Mesh {

    static final String ROOT="models/formed/electric_implosion_compressor";

    static final String[] SOLID={"Housing","Crown","West","East"},FIELD={"Charcoal0","Charcoal1","Diamond","Charge0","Charge1","Discharge","Pinch0","Pinch1"},METALS={"Steel","Nickel","Pearl","Slate","Oxide","Invar","Graphite","Seal","Brass","Copper","Enamel","Gun"};

    static final int FRAMES=149;

    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}

    record Field(ShmMesh mesh,int group,int mat,int[] ch,int window){}


    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();

    final ShmMesh[] bodies=new ShmMesh[4];

    final float[][][] positions=new float[3][FRAMES][3],rotations=new float[3][FRAMES][4],tracks=new float[8][FRAMES][20];

    final float[][][] weights=new float[1][8][20];final boolean[][] visible=new boolean[1][8],solidOn=new boolean[1][4];

    final int[] parents=new int[8]; final Matrix4f[][] pose=new Matrix4f[1][4];final float[][] colors=new float[24][4]; final boolean[][] modes=new boolean[4][8];

    

    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("EIC-2 "+msg);}

    private static float num(JsonArray a,int i) throws IOException {

        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;

    }

    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{

        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));

    }

    Eic2Mesh(MachineUpload<?> in) throws IOException {

        JsonObject d;

        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=MeshTimeline.read(r, FIELD, tracks, 8, null, false);}

        require("EIC-2".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==40

             && "abe55e459b7ee4caf6697a2353b8efb4d54502306e0248031fbbc07414a58408".equals(d.get("gridSha256").getAsString()),"mismatched revision");

        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==24,"material count");

        var ids=new HashMap<String,Integer>();

        for(int i=0;i<24;i++) ids.put(mats.get(i).getAsString(),i);

        for(int i=0;i<12;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");

        for(int k=0;k<8;k++){parents[k]=List.of(SOLID).indexOf(d.getAsJsonObject("effectParents").get(FIELD[k]).getAsString());require(parents[k]>=0,"unknown field parent");}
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

                    require(m>=0&&m<14,"fixture palette");solids.add(new Solid(mesh,g,m,first,count));

                }

                require(end==mesh.indexCount(),"unassigned physical triangles");

            }



            for(int g=0;g<3;g++){

                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"pump track");

                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);

                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);

                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");

            }

            require(s.read()==-1,"extra rigid payload");

        }

        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");
        var b = in.readField(open(in, ".field.gz"), 112152);

        
        int triangles=0;

        for(var entry:f.getAsJsonArray("arrays")){

            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());

            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();

            require(g>=0&&mat>=0&&mat<24&&nv>0&&nv<=65536&&nt>0&&nt<=65536,"field segment");

            int p=slice(a.getAsJsonArray("position3"),nv*12,b),uv=slice(a.getAsJsonArray("uv2"),nv*8,b),idx=slice(a.getAsJsonArray("indices"),nt*12,b);

            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()],mask=new int[nv];

            require(delta.length==ft.getAsJsonObject(FIELD[g]).getAsJsonArray("channels").size(),"morph count");

            for(int k=0;k<delta.length;k++){delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);for(int v=0;v<nv;v++){int off=delta[k]+v*12;

              if(b.getFloat(off)!=0||b.getFloat(off+4)!=0||b.getFloat(off+8)!=0)mask[v]|=1<<k;}}

            for(int win=0;win<(g==5?2:1);win++){
            int scope=g!=5?-1:win==0?0b11111:0b111110001;
            var batches = in.batches();
            batches.split(b, idx, nt, mask, scope);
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

               require(mat < 24, "unexpected translucent material");
               for (int triIndex = 0; triIndex < ts.size(); triIndex++) {
                  int tri = ts.triangle(triIndex);
                  for (int j = 0; j < 3; j++) {
                     int vertex = b.getInt(idx + 4 * (3 * tri + j));
                     dest.putInt(vs.get(vertex));
                  }
               }
               dest.flip();fields.add(new Field(mesh,g,mat,ch,g==5?win:-1));if(win==0)triangles+=ts.size();

            }

        }

        }
        require(triangles==450,"triangle census");

    }

    private static void floats(DataInputStream in,float[][] out)throws IOException{

        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}

    }

    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{

        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;

    }



    int parent(int g){return parents[g];}

    void sample(Matrix4f mv,float f,boolean effects,boolean diamond){
      f=Math.max(0,Math.min(FRAMES-1,f));int a=(int)f,b=Math.min(FRAMES-1,a+1);float u=f-a;
      pose[0][0].set(mv);for(int i=0;i<3;i++){var tr=positions[i];pose[0][i+1].set(mv).translate(tr[a][0]+(tr[b][0]-tr[a][0])*u,tr[a][1]+(tr[b][1]-tr[a][1])*u,tr[a][2]+(tr[b][2]-tr[a][2])*u);}
      for(int g=0;g<8;g++){for(int k=0;k<20;k++)weights[0][g][k]=tracks[g][a][k]+(tracks[g][b][k]-tracks[g][a][k])*u;
        visible[0][g]=effects && (g>2||diamond);}
    }
}
