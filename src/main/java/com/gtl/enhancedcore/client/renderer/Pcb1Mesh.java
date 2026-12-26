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
final class Pcb1Mesh {
    static final String ROOT="models/formed/pcb_factory";
    static final String[] SOLID={"Housing","Scanner","Probe"},FIELD={"Laminate","Blank","Jet","Line","Fence","Tell","Status","Pressure"},METALS={"Steel","Nickel","Slate","Graphite","Enamel","Bronze","Gun","Seal","Iris","Marine","Board","Copper"};
    static final int FRAMES=281;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat){}
    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[3];final Matrix4f[] pose={new Matrix4f(),new Matrix4f(),new Matrix4f()};
    final float[][] colors=new float[15][4], boardDy=new float[25][24]; final float[] row=new float[28],weights=new float[34];
    final int[] parents=new int[8];final int[] spans={24,2,1,1,1,1,1,1};
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("PCB-1 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Pcb1Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("PCB-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "1560b99956e6fd86c9abb64e91c07bb49212c72dc80eb31a7a8b0ee5a2edd1bf".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==15,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<15;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<12;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        require(Objects.equals(ids.get("Beam"),14),"pipe palette");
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
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"rig parent");
                require(s.readUnsignedShort()==FRAMES,"translations");
                for(int i=0;i<FRAMES;i++){float x=s.readFloat(),y=s.readFloat(),z=s.readFloat();
                  float px=com.gtl.enhancedcore.common.pcb.Pcb1Motion.x(i),v=g==0?0:com.gtl.enhancedcore.common.pcb.Pcb1Motion.z(i);
                  require(Math.abs(x-px)<.0001&&Math.abs(y-15-.8*v)<.0001&&Math.abs(z-4+.6*v)<.0001,"incorrect independent rig");}
                require(s.readUnsignedShort()==FRAMES,"rotations");for(int i=0;i<FRAMES;i++)
                  require(s.readFloat()==0&&s.readFloat()==0&&s.readFloat()==0&&s.readFloat()==1,"non-translating rig");
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");
            }
            require(s.read()==-1,"extra rigid payload");
        }
        var f=d.getAsJsonObject("field");var ep=d.getAsJsonObject("effectParents");int[] wanted={0,0,1,1,1,1,2,2};
        for(int g=0;g<8;g++){parents[g]=List.of(SOLID).indexOf(ep.get(FIELD[g]).getAsString());require(parents[g]==wanted[g],"wrong effect parent");}
        byte[] raw;try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(23953);require(raw.length==23952,"field size");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);int tris=0;int groupBits=0;
        for(var entry:f.getAsJsonArray("arrays")){in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),m=ids.get(a.get("material").getAsString());
         require(g>=0&&(groupBits&(1<<g))==0&&(g==0?m==10:g==1?m==11:m>=12),"field material");groupBits|=1<<g;
         int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();require(nv>0&&nv<=82&&nt>0&&nt<=80&&(g!=0||nv==50),"field census");
         int p=slice(a.getAsJsonArray("position3"),nv*12,b),u=slice(a.getAsJsonArray("uv2"),nv*8,b),i=slice(a.getAsJsonArray("indices"),nt*12,b);
         var ds=a.getAsJsonArray("morphs");require(ds.size()==spans[g],"weight span");int[] delta=new int[ds.size()];for(int k=0;k<delta.length;k++)delta[k]=slice(ds.get(k).getAsJsonArray(),nv*12,b);
         var mesh=ShmMesh.syphon(nv,nt*3,in,11);var dest=mesh.riftBytes();
         for(int v=0;v<nv;v++){for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+v*12+4*j));for(int j=0;j<2;j++)dest.putFloat(b.getFloat(u+v*8+4*j));
           if(g==0){for(int k=0;k<24;k++){int z=delta[k]+v*12;float xx=b.getFloat(z),yy=b.getFloat(z+4),zz=b.getFloat(z+8);
             require(Math.abs(xx)<.00001&&Math.abs(zz+.75*yy)<.00001,"board motion off plane");
             if((v&1)==0)boardDy[v/2][k]=yy;else require(Math.abs(boardDy[v/2][k]-yy)<.00001,"board row split");}}
           for(int k=0;k<11;k++)for(int j=0;j<3;j++)dest.putFloat(g!=0&&k<delta.length?b.getFloat(delta[k]+v*12+4*j):0);}
         for(int k=0;k<nt*3;k++){int v=b.getInt(i+k*4);require(v>=0&&v<nv,"index bounds");dest.putInt(v);}
         dest.flip();fields.add(new Field(mesh,g,m));tris+=nt;}
        require(groupBits==255&&tris==218,"missing board/optics");
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }
    void sample(Matrix4f model,com.gtl.enhancedcore.common.pcb.Pcb1Site.Clock clock,long t,float sub){
      for(int k=0;k<34;k++)weights[k]=clock.value(t,sub,k);float x=weights[0],v=weights[1];
      pose[0].set(model);pose[1].set(model).translate(x,15f,4f);pose[2].set(model).translate(x,15+.8f*v,4-.6f*v);
      for(int r=0;r<25;r++){float dy=0;for(int k=0;k<24;k++)dy+=boardDy[r][k]*weights[k+2];row[r]=dy;}
    }
}