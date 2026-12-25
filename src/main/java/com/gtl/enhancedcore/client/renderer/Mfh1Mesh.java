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
final class Mfh1Mesh {
    static final String ROOT="models/formed/mega_fluid_heater";
    static final String[] SOLID={"Housing","Inlet","Discharge"}, FIELD={"Fill","Current","Gauge"};
    static final String[] METALS={"Steel","Nickel","Slate","Graphite","Enamel","Bronze","Gun","Seal","Winding","Marine"};
    static final int FRAMES=281;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat){}
    final ArrayList<Solid> solids=new ArrayList<>();
    final ArrayList<Field> fields=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[3];
    final float[][][] positions=new float[2][FRAMES][3], rotations=new float[2][FRAMES][4];
    final Matrix4f[] pose={new Matrix4f(),new Matrix4f(),new Matrix4f()};
    final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();
    final float[][][] tracks=new float[3][FRAMES][7];
    final float[][] weights=new float[3][7], colors=new float[66][4],film=new float[3][3];
    final float[] filmX=new float[8844],filmY=new float[8844],filmZ=new float[8844];
    final int[] filmIndices=new int[8844];
    final long[] order=new long[8844]; int filmCount=0;
    float oldX=Float.NaN,oldY,oldZ;
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("MFH-1 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Mfh1Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("MFH-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "a7d0cfd06b379a52d8871ae48c3ea918f66c38e487e64b68beaf4181d3dbada3".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==66,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<66;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<10;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        require(Objects.equals(ids.get("Silica"),63)&&Objects.equals(ids.get("Flint"),64)&&Objects.equals(ids.get("Tint"),65),"pipe palette");
        for(var e:d.getAsJsonObject("emissive").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);
        }
        for(var e:d.getAsJsonObject("film").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); for(int j=0;j<3;j++)film[i-63][j]=num(a,j+1);
        }
        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){
            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==3&&s.readUnsignedShort()==1&&s.readUnsignedShort()==2,"invalid SHM header");
            for(int g=0;g<3;g++){
                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);
                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;
                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){
                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;
                    if(m<63)solids.add(new Solid(mesh,g,m,first,count));
                    for(int k=first;k<end;k+=3){
                        float x=0,y=0,z=0;
                        for(int j=0;j<3;j++){
                            int v=data.getInt(vertexBytes+(k+j)*4);require(v>=0&&v<nv&&(data.get(v*28+23)&255)==m,"bad material index");
                            if(m>=63){x+=data.getFloat(v*28);y+=data.getFloat(v*28+4);z+=data.getFloat(v*28+8);}
                        }
                        if(m>=63){require(g==0&&filmCount<order.length,"pipe triangles");int n=filmCount++;
                            filmIndices[n]=k;filmX[n]=x/3;filmY[n]=y/3;filmZ[n]=z/3;}
                    }
                }
                require(end==mesh.indexCount(),"unassigned physical triangles");
            }
            require(filmCount==order.length,"pipe triangle count");
            for(int g=0;g<2;g++){
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"pump track");
                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);
                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");
            }
            require(s.read()==-1,"extra rigid payload");
        }
        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(2635937);require(raw.length==2635936,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        for(int g=0;g<3;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");
            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==(g==1?5:7),"optical channels");
                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=13&&mat<=62&&nv>0&&nv<=32768&&nt>0&&nt<=32768,"field chunk");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),u=slice(a.getAsJsonArray("uv2"),nv*8,b),i=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()];
            require(delta.length==(g==1?5:7),"field morph count");
            for(int k=0;k<delta.length;k++)delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);
            var mesh=ShmMesh.aep(nv,nt*3,in);var dest=mesh.riftBytes();
            for(int v=0;v<nv;v++){
                for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+v*12+4*j));
                for(int j=0;j<2;j++)dest.putFloat(b.getFloat(u+v*8+4*j));
                for(int k=0;k<7;k++)for(int j=0;j<3;j++)dest.putFloat(k<delta.length?b.getFloat(delta[k]+v*12+4*j):0);
            }
            for(int k=0;k<nt*3;k++){int v=b.getInt(i+k*4);require(v>=0&&v<nv,"field triangle");dest.putInt(v);}
            dest.flip();fields.add(new Field(mesh,g,mat));triangles+=nt;
        }
        require(fields.size()==53&&triangles==43432,"incomplete field");
    }
    private static void floats(DataInputStream in,float[][] out)throws IOException{
        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }
    void sample(Matrix4f model,float frame,float bias){
        float f=Float.isFinite(frame)?Math.max(0,Math.min(280,frame)):0;int i=(int)f,j=Math.min(i+1,280);float t=f-i;
        pose[0].set(model);
        for(int g=0;g<2;g++){
            float[] p=positions[g][i],q=positions[g][j],a=rotations[g][i],b=rotations[g][j];
            qa.set(a[0],a[1],a[2],a[3]);qb.set(b[0],b[1],b[2],b[3]);qa.slerp(qb,t);
            pose[g+1].set(model).translate(p[0]+(q[0]-p[0])*t,p[1]+(q[1]-p[1])*t,p[2]+(q[2]-p[2])*t).rotate(qa).rotateZ((float)Math.toRadians(g==0?bias:-bias));
        }
        for(int g=0;g<3;g++)for(int c=0;c<7;c++){float a=tracks[g][i][c];weights[g][c]=a+(tracks[g][j][c]-a)*t;}
    }
    void softenOptics(float source,float fraction){
        if(!Float.isFinite(source)||source<0||!Float.isFinite(fraction)||fraction>=1)return;
        float f=Math.min(280,source);int lo=(int)f,hi=Math.min(280,lo+1);float partial=f-lo,k=Math.max(0,fraction);
        for(int g=0;g<3;g++)for(int c=0;c<7;c++){
            float a=tracks[g][lo][c],start=a+(tracks[g][hi][c]-a)*partial;
            weights[g][c]=start+k*(weights[g][c]-start);
        }
    }
    /** Orthographic and perspective eye-depth sorting; translation cancels from the comparison. */
    void sortFilm(Matrix4f m){
        float x=m.m02(),y=m.m12(),z=m.m22();
        if(x==oldX&&y==oldY&&z==oldZ)return;
        oldX=x;oldY=y;oldZ=z;
        for(int i=0;i<filmCount;i++){
            int bits=Float.floatToRawIntBits(x*filmX[i]+y*filmY[i]+z*filmZ[i]);
            int signed=bits^((bits>>31)&0x7fffffff);
            order[i]=((long)signed<<32)|i;
        }
        Arrays.sort(order);
    }
}
