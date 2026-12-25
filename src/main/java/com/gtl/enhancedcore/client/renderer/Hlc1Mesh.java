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
final class Hlc1Mesh {
    static final String ROOT="models/formed/hydrothermal_leaching_complex";
    static final String[] SOLID={"Housing","Press","Ribbon"}, FIELD={"Liquor","Steam","HotMeter","Bath","Bubbles","ColdMeter"};
    static final String[] METALS={"Steel","Nickel","Slate","Graphite","Enamel","Bronze","Gun","Seal","Iris","Marine"};
    static final int FRAMES=281;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat){}
    final ArrayList<Solid> solids=new ArrayList<>();
    final ArrayList<Field> fields=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[3];
    final float[][][] positions=new float[2][FRAMES][3],rotations=new float[2][FRAMES][4],tracks=new float[6][FRAMES][21];
    final Matrix4f[] pose={new Matrix4f(),new Matrix4f(),new Matrix4f()};
    final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();
    final float[][] weights=new float[6][21], colors=new float[23][4];final boolean[] on=new boolean[6];
    final ArrayList<Optics> optics=new ArrayList<>();final long[] sorted=new long[10660+1536];int used;
    /** One bounded, physical-lane-local morph upload only when authored weights change; skip zero channels.
     * No giant attribute arrays/GL4 requirements; closing the root asset releases ShmMesh VAOs/VBOs. */
    static class Optics {
      ShmMesh mesh;int mat,group,first,count,vbo;int[] indices;float[] base,centres,wlast;
      float[][] delta; ByteBuffer upload;
      void update(float[] w){
       if(java.util.Arrays.equals(wlast,w))return;System.arraycopy(w,0,wlast,0,21);int n=base.length;
       for(int v=0;v<n;v+=3){float x=base[v],y=base[v+1],z=base[v+2];for(int k=0;k<21;k++){float a=w[k];if(a==0)continue;float[] d=delta[k];x+=a*d[v];y+=a*d[v+1];z+=a*d[v+2];}
        int off=(v/3)*28;upload.putFloat(off,x).putFloat(off+4,y).putFloat(off+8,z);}
       for(int t=0;t<count;t+=3){for(int a=0;a<3;a++)centres[t+a]=(upload.getFloat(indices[t]*28+a*4)+upload.getFloat(indices[t+1]*28+a*4)+upload.getFloat(indices[t+2]*28+a*4))/3f;}
       com.mojang.blaze3d.platform.GlStateManager._glBindVertexArray(mesh.vao());int before=org.lwjgl.opengl.GL11.glGetInteger(34964);
       if(vbo==0)vbo=org.lwjgl.opengl.GL20.glGetVertexAttribi(0,34975);
       com.mojang.blaze3d.platform.GlStateManager._glBindBuffer(34962,vbo);
       org.lwjgl.opengl.GL15.glBufferSubData(34962,0L,upload);com.mojang.blaze3d.platform.GlStateManager._glBindBuffer(34962,before);
      }
    }
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("HLC-1 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Hlc1Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("HLC-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "4fa7024b50b7999d6b04a0cba0f815c9c29fc35164df2cc07f0ae8497d16ad52".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==23,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<23;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<10;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        require(Objects.equals(ids.get("Quartz"),16) && d.get("machine").getAsString().equals("gtl_enhancedcore:hydrothermal_leaching_complex"),"physical quartz");
        for(int g=0;g<6;g++){var route=d.getAsJsonObject("routes").getAsJsonArray(g<3?"digestion":"dissolution");require(route.contains(new JsonPrimitive(FIELD[g])) && d.getAsJsonObject("effectParents").get(FIELD[g]).getAsString().equals("Housing"),"route parent");}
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
                    Optics op=null;if(m!=16)solids.add(new Solid(mesh,g,m,first,count));else{require(g==0 && count==4608,"quartz shell");op=new Optics();op.mesh=mesh;op.mat=m;op.group=-1;op.first=first;op.count=count;op.centres=new float[count];optics.add(op);}
                    for(int k=first;k<end;k+=3){for(int j=0;j<3;j++){int v=data.getInt(vertexBytes+(k+j)*4);require(v>=0&&v<nv&&(data.get(v*28+23)&255)==m,"physical material");if(op!=null)for(int a0=0;a0<3;a0++)op.centres[k-first+a0]+=data.getFloat(v*28+a0*4)/3f;}}
                }
                require(end==mesh.indexCount(),"unassigned physical triangles");
            }
            require(optics.size()==1,"missing quartz");
            for(int g=0;g<2;g++){
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"pump track");
                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);
                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");
            }
            require(s.read()==-1,"extra rigid payload");
        }
        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(2823713);require(raw.length==2823712,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        for(int g=0;g<6;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");
            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==21,"optical channels");
                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=10&&mat<=22&&nv>0&&nv<=32768&&nt>0&&nt<=32768,"field chunk");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),u=slice(a.getAsJsonArray("uv2"),nv*8,b),i=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()];
            require(delta.length==21,"field morph count");
            for(int k=0;k<delta.length;k++)delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);
            var op=new Optics();op.mat=mat;op.group=g;op.count=nt*3;op.centres=new float[op.count];op.indices=new int[op.count];op.base=new float[nv*3];op.delta=new float[21][nv*3];op.wlast=new float[21];Arrays.fill(op.wlast,Float.NaN);op.upload=ByteBuffer.allocateDirect(nv*28).order(ByteOrder.LITTLE_ENDIAN);
            // Regular SHM1 position/UV/colour/normal layout so opaque and transparent layers share the same guarded draw path.
            var rawMesh=new ByteArrayOutputStream(32+nv*28+nt*12);var out=new DataOutputStream(rawMesh);out.writeInt(nv);out.writeInt(nt*3);
            for(float bb:new float[]{-60,15,-25,62,72,30})out.writeFloat(bb);
            for(int v=0;v<nv;v++){int off=v*28;for(int a0=0;a0<3;a0++){float x=b.getFloat(p+v*12+a0*4);op.upload.putFloat(off+a0*4,x);op.base[3*v+a0]=x;for(int k=0;k<21;k++)op.delta[k][3*v+a0]=b.getFloat(delta[k]+v*12+a0*4);}
             op.upload.putFloat(off+12,b.getFloat(u+v*8)).putFloat(off+16,b.getFloat(u+v*8+4)).putInt(off+20,0x00ffffff | (mat<<24)).putInt(off+24,0x00007f00);}
            byte[] vv=new byte[nv*28];op.upload.duplicate().get(vv);out.write(vv);
            for(int j=0;j<nt*3;j++){int v=b.getInt(i+j*4);require(v>=0&&v<nv,"field index");op.indices[j]=v;out.writeInt(Integer.reverseBytes(v));}
            op.mesh=ShmMesh.read(new DataInputStream(new ByteArrayInputStream(rawMesh.toByteArray())),in);optics.add(op);triangles+=nt;
        }
        require(optics.size()==11&&triangles==10660,"incomplete field");
    }
    private static void floats(DataInputStream in,float[][] out)throws IOException{
        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }
    void sample(Matrix4f model,float left,float right,float bias,float fromL,float blendL,float fromR,float blendR){
      pose[0].set(model);
      for(int g=0;g<2;g++){float f=clamp(g==0?left:right),u=f-(int)f;int a=(int)f,b=Math.min(280,a+1);var p=positions[g][a];var q=positions[g][b];var ra=rotations[g][a];var rb=rotations[g][b];
       qa.set(ra[0],ra[1],ra[2],ra[3]);qb.set(rb[0],rb[1],rb[2],rb[3]);qa.slerp(qb,u);
       float y=p[1]+u*(q[1]-p[1]);if(g==0&&fromL>=0&&blendL<1)y+=(com.gtl.enhancedcore.common.hlc.Hlc1Motion.lift(fromL)-y)*(1-blendL);
       pose[g+1].set(model).translate(p[0]+u*(q[0]-p[0]),y,p[2]+u*(q[2]-p[2])).rotate(qa);
       if(g==1)pose[2].rotateX((float)Math.toRadians(bias));}
      for(int g=0;g<6;g++){float f=clamp(g<3?left:right),from=g<3?fromL:fromR,blend=g<3?blendL:blendR;on[g]=false;for(int k=0;k<21;k++){
       float x=weight(g,k,f);if(from>=0 && blend<1)x+=(weight(g,k,clamp(from))-x)*(1-blend);weights[g][k]=x;on[g]|=x>0.000001f;}}
    }
    float weight(int g,int k,float f){int i=(int)f;return tracks[g][i][k]+(tracks[g][Math.min(280,i+1)][k]-tracks[g][i][k])*(f-i);}
    static float clamp(float f){return Float.isFinite(f)?Math.max(0,Math.min(280,f)):0;}
    void sort(Matrix4f m,boolean effects){int n=0;float x=m.m02(),y=m.m12(),z=m.m22();for(int j=0;j<optics.size();j++){var op=optics.get(j);
       if(op.group>=0){if(!effects||!on[op.group])continue;op.update(weights[op.group]);}
       for(int i=0;i<op.count;i+=3){var c=op.centres;int bits=Float.floatToRawIntBits(x*c[i]+y*c[i+1]+z*c[i+2]);int signed=bits^((bits>>31)&0x7fffffff);sorted[n++]=((long)signed<<32)|((long)j<<24)|i;}}
       Arrays.sort(sorted,0,n);used=n;
    }
}
