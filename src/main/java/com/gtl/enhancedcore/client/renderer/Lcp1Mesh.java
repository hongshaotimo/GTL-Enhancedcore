package com.gtl.enhancedcore.client.renderer;

import com.google.gson.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.lcp.Lcp1Clock;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import com.mojang.blaze3d.platform.GlStateManager;

/** One fixed shell, two independently rotating SHM bodies. Quartz and all authored
 * jacket triangles share a dedicated dynamic VAO so sorting is global, not per material. */
final class Lcp1Mesh {
    static final String ROOT="models/formed/large_chemical_plant";
    static final String[] SOLID={"Housing","ColdRotor","HotRotor"};
    static final String[] METALS={"Steel","Nickel","Pearl","Slate","Oxide","Invar","Graphite","Seal","Brass","Copper","Enamel","Gun","Lagoon"};
    static final int FRAMES=161,QUARTZ=27,COLD=28,HOT=29;
    private static final String TIMELINE_SHA="664a54e14b4a894358430afedbe75b9e1013a1b88614f361ccc8e17b9057c216";
    private static final String FIELD_SHA="24c9d735afb2264d3c3ef9db730d3a29a0c196adb8f6ef2838a6ca439436e1e9";
    private static final String SHM_SHA="a6e54c0191c643c76cff663e4445108be06fff8104a2cd596108013575d24d18";
    private static final String GRID_SHA="d559fdef801c939dcdb2d5caeafd3035247c901c720031bc96bb4d4efc0cfdf5";
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(int start,int count,int group,float[] base,float[][] delta){}
    final ArrayList<Solid> solids=new ArrayList<>();
    final ArrayList<Field> fields=new ArrayList<>();
    final float[][] colors=new float[30][4];
    final Matrix4f[] pose={new Matrix4f(),new Matrix4f(),new Matrix4f()};
    private final float[][][] positions=new float[2][FRAMES][3],rotations=new float[2][FRAMES][4],keys=new float[2][FRAMES][32];
    private final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();
    final ShmMesh optical;
    private final ByteBuffer vertices,indices;
    private final int[] triangles,triangleMat;
    private final int quartzTriangles;
    private final float[] points;
    private final long[] sorted;
    float effect;
    int opaqueCount,translucentCount;
    private float lastFrame=-1;
    private boolean vertexDirty=true;
    private int vertexBuffer;

    private static void require(boolean b,String msg)throws IOException{if(!b)throw new IOException("LCP-1 "+msg);}
    private static float finite(float f)throws IOException{require(Float.isFinite(f),"nonfinite sample");return f;}
    private static float num(JsonArray a,int i)throws IOException{return finite(a.get(i).getAsFloat());}
    private static void floats(DataInputStream in,float[][] out)throws IOException{for(var row:out)for(int i=0;i<row.length;i++)row[i]=finite(in.readFloat());}
    private static byte[] verified(MachineUpload<?> in,String suffix,String hash,int cap)throws IOException{
        byte[] b;try(var s=((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix))){b=s.readNBytes(cap+1);}
        try{require(b.length<=cap&&HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)).equals(hash),"asset mismatch "+suffix);}
        catch(NoSuchAlgorithmException e){throw new IOException(e);}in.check();return b;
    }
    private static DataInputStream unzip(byte[] p)throws IOException{return new DataInputStream(new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(p))));}
    private static int slice(JsonArray a,int len,ByteBuffer b)throws IOException{
        int i=a.get(0).getAsInt();require(i>=0&&i%4==0&&a.get(1).getAsInt()==len&&i<=b.limit()-len,"field slice");return i;
    }
    /** CPU packed 28-byte SHM vertex layout; alpha is material number, not opacity. */
    private static final class Builder{
        final ByteBuffer v=ByteBuffer.allocate(1<<20).order(ByteOrder.LITTLE_ENDIAN);
        final int[] i=new int[3*(768+6720)],m=new int[768+6720];
        int nt=0;
        int vertex(float x,float y,float z,float u,float w,int material)throws IOException{
            int index=v.position()/28;require(v.remaining()>=28,"optical vertex cap");
            v.putFloat(finite(x)).putFloat(finite(y)).putFloat(finite(z)).putFloat(finite(u)).putFloat(finite(w));
            v.put((byte)255).put((byte)255).put((byte)255).put((byte)material).put((byte)0).put((byte)127).put((byte)0).put((byte)0);
            return index;
        }
        void triangle(int x,int y,int z,int mat)throws IOException{
            require(nt<m.length,"optical triangle cap");m[nt]=mat;i[nt*3]=x;i[nt*3+1]=y;i[nt*3+2]=z;nt++;
        }
        int nv(){return v.position()/28;}
        ShmMesh create(MachineUpload<?> in)throws IOException{
            var bytes=new ByteArrayOutputStream(v.position()+i.length*4+32);
            try(var s=new DataOutputStream(bytes)){
                s.writeInt(nv());s.writeInt(nt*3);
                for(float x:new float[]{-32,-1,-16,32,36,16})s.writeFloat(x);
                s.write(v.array(),0,v.position());
                for(int k=0;k<nt*3;k++)s.writeInt(Integer.reverseBytes(i[k]));
            }
            try(var s=new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))){return ShmMesh.read(s,in);}
        }
    }
    Lcp1Mesh(MachineUpload<?> in)throws IOException{
        var d=JsonParser.parseString(new String(verified(in,".timeline.json",TIMELINE_SHA,4<<20),StandardCharsets.UTF_8)).getAsJsonObject();
        require("LCP-1".equals(d.get("version").getAsString())&&"gtceu:large_chemical_plant".equals(d.get("machine").getAsString())&&d.get("fps").getAsInt()==40
          &&GRID_SHA.equals(d.get("gridSha256").getAsString())&&SHM_SHA.equals(d.getAsJsonObject("sha256").get("large_chemical_plant.bin.gz").getAsString()),"version binding");
        var ids=new HashMap<String,Integer>();var mat=d.getAsJsonArray("materialIndex");require(mat.size()==30,"palette");
        for(int i=0;i<30;i++)ids.put(mat.get(i).getAsString(),i);
        for(int i=0;i<METALS.length;i++)require(Objects.equals(ids.get(METALS[i]),i),"metal order");
        require(Objects.equals(ids.get("Quartz"),QUARTZ)&&Objects.equals(ids.get("Cold"),COLD)&&Objects.equals(ids.get("Hot"),HOT),"film order");
        for(var e:d.getAsJsonObject("emissive").entrySet()){
            var a=e.getValue().getAsJsonArray();int j=ids.get(e.getKey());for(int k=0;k<3;k++)colors[j][k]=num(a.get(0).getAsJsonArray(),k);colors[j][3]=num(a,1);
        }
        Builder builder=new Builder();
        try(var s=unzip(verified(in,".bin.gz",SHM_SHA,16<<20))){
            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==3&&s.readUnsignedShort()==1&&s.readUnsignedShort()==2,"SHM header");int total=0;
            for(int g=0;g<3;g++){
                in.check();var mesh=ShmMesh.read(s,in);int end=0;
                var buf=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);int idx=buf.limit()-mesh.indexCount()*4;
                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){
                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"SHM material segment");
                    if(m==QUARTZ){
                        require(g==0,"glass parent");var remap=new HashMap<Integer,Integer>();
                        for(int i=0;i<count;i+=3){
                            int[] tri=new int[3];
                            for(int j=0;j<3;j++){
                                int v=buf.getInt(idx+4*(first+i+j));
                                require(v>=0&&v<idx/28,"Quartz index");Integer p=remap.get(v);
                                if(p==null){
                                    int o=v*28;p=builder.vertex(buf.getFloat(o),buf.getFloat(o+4),buf.getFloat(o+8),buf.getFloat(o+12),buf.getFloat(o+16),m);remap.put(v,p);
                                }
                                tri[j]=p;
                            }builder.triangle(tri[0],tri[1],tri[2],m);
                        }
                    }else solids.add(new Solid(mesh,g,m,first,count));
                    end+=count;
                }require(end==mesh.indexCount(),"rigid triangles");total+=end/3;
            }
            require(total==78852&&builder.nt==768,"rigid/Quartz triangle census");
            for(int g=0;g<2;g++){
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"body track");
                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);
                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);
                for(var q:rotations[g])require(Math.abs(q[0]*q[0]+q[1]*q[1]+q[2]*q[2]+q[3]*q[3]-1)<.001,"quaternion");
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"body scale");
            }require(s.read()==-1,"extra SHM payload");
        }
        quartzTriangles=builder.nt;
        var f=d.getAsJsonObject("field");require(FIELD_SHA.equals(f.get("sha256").getAsString()),"field hash");
        byte[] raw;try(var s=unzip(verified(in,".field.gz",FIELD_SHA,4<<20))){raw=s.readNBytes(1968129);require(raw.length==1968128&&s.read()==-1,"field byte count");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        String[] groups={"ColdJacket","HotJacket"};
        for(int g=0;g<2;g++){
            require("Housing".equals(d.getAsJsonObject("effectParents").get(groups[g]).getAsString()),"optical parent");
            var t=f.getAsJsonObject("tracks").getAsJsonObject(groups[g]);var k=t.getAsJsonArray("keys");
            require(t.getAsJsonArray("channels").size()==32&&k.size()==FRAMES,"jacket track dimensions");
            for(int j=0;j<FRAMES;j++){
                var row=k.get(j).getAsJsonArray();require(row.size()==32,"jacket key");
                for(int c=0;c<32;c++)keys[g][j][c]=num(row,c);
            }
        }
        for(var e:f.getAsJsonArray("arrays")){
            in.check();var a=e.getAsJsonObject();int g=List.of(groups).indexOf(a.get("group").getAsString()),m=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt(),off=builder.nv();
            require(g>=0&&m>=METALS.length&&m<30&&m!=QUARTZ&&nv>0&&nv<=65536&&nt>0&&nt<=6720,"optical field dimensions");
            int po=slice(a.getAsJsonArray("position3"),nv*12,b),uv=slice(a.getAsJsonArray("uv2"),nv*8,b),ii=slice(a.getAsJsonArray("indices"),nt*12,b);
            var mo=a.getAsJsonArray("morphs");require(mo.size()==32,"morph count");float[][] delta=new float[32][nv*3];float[] base=new float[nv*3];
            for(int k=0;k<32;k++){int at=slice(mo.get(k).getAsJsonArray(),nv*12,b);for(int j=0;j<nv*3;j++)delta[k][j]=finite(b.getFloat(at+j*4));}
            for(int j=0;j<nv;j++){
                int p=po+j*12;for(int k=0;k<3;k++)base[j*3+k]=finite(b.getFloat(p+4*k));
                builder.vertex(base[j*3],base[j*3+1],base[j*3+2],b.getFloat(uv+j*8),b.getFloat(uv+j*8+4),m);
            }
            for(int j=0;j<nt;j++){
                int x=b.getInt(ii+j*12),y=b.getInt(ii+j*12+4),z=b.getInt(ii+j*12+8);
                require(x>=0&&x<nv&&y>=0&&y<nv&&z>=0&&z<nv,"field triangle index");builder.triangle(off+x,off+y,off+z,m);
            }
            fields.add(new Field(off,nv,g,base,delta));
        }
        require(builder.nt==768+6720,"optical triangle census");
        optical=builder.create(in);triangles=builder.i;triangleMat=builder.m;
        vertices=ByteBuffer.allocateDirect(builder.v.position()).order(ByteOrder.LITTLE_ENDIAN);vertices.put(builder.v.array(),0,builder.v.position()).flip();
        indices=ByteBuffer.allocateDirect(triangles.length*4).order(ByteOrder.nativeOrder());
        points=new float[builder.nv()*3];for(int j=0;j<points.length/3;j++)for(int k=0;k<3;k++)points[j*3+k]=vertices.getFloat(j*28+4*k);
        sorted=new long[builder.nt];
    }
    void sample(Matrix4f mv,Lcp1Clock c,long tick,float partial,boolean fx){
        float f=Math.max(0,Math.min(160,c.frame(tick,partial)));int a=(int)f,b=Math.min(160,a+1);float u=f-a;
        pose[0].set(mv);
        for(int g=0;g<2;g++){
            float[] p=positions[g][a],p1=positions[g][b],q=rotations[g][a],r=rotations[g][b];
            qa.set(q[0],q[1],q[2],q[3]);qb.set(r[0],r[1],r[2],r[3]);qa.slerp(qb,u);
            pose[g+1].set(mv).translate(p[0]+(p1[0]-p[0])*u,p[1]+(p1[1]-p[1])*u,p[2]+(p1[2]-p[2])*u).rotate(qa);
        }
        effect=fx&&c.state()!=0&&c.mode()>0?Math.max(0,Math.min(1,c.effect(tick,partial))):0;
        if(effect>0&&f!=lastFrame){
            lastFrame=f;vertexDirty=true;
            for(var field:fields){
                int at=field.start*3,n=field.count*3;System.arraycopy(field.base,0,points,at,n);
                for(int k=0;k<32;k++){
                    float w=keys[field.group][a][k]+(keys[field.group][b][k]-keys[field.group][a][k])*u;
                    if(w!=0)for(int j=0;j<n;j++)points[at+j]+=field.delta[k][j]*w;
                }
                for(int j=0;j<field.count;j++)for(int k=0;k<3;k++)vertices.putFloat((field.start+j)*28+k*4,points[at+j*3+k]);
            }
        }
    }
    /** Sort all film (and fading emissive) triangles together, in eye depth after the
     * actual orientation. Full-opacity indicator meshes still contribute depth first.
     * This is one VBO update only when phase changes and one sorted EBO update per view. */
    void uploadSorted(){
        GlStateManager._glBindVertexArray(optical.vao());
        if(vertexDirty){
            if(vertexBuffer==0)vertexBuffer=GL20.glGetVertexAttribi(0,GL15.GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER,vertexBuffer);
            vertices.position(0);GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER,0L,vertices);
            vertexDirty=false;
        }
        indices.clear();int n=0;opaqueCount=0;
        int total=effect>0?triangleMat.length:quartzTriangles;
        var m=pose[0];
        for(int t=0;t<total;t++){
            int j=t*3;int mat=triangleMat[t];
            if(effect>=.999999f&&mat<QUARTZ){
                indices.putInt(triangles[j]).putInt(triangles[j+1]).putInt(triangles[j+2]);opaqueCount+=3;continue;
            }
            int x=triangles[j]*3,y=triangles[j+1]*3,z=triangles[j+2]*3;
            float px=(points[x]+points[y]+points[z])/3,py=(points[x+1]+points[y+1]+points[z+1])/3,pz=(points[x+2]+points[y+2]+points[z+2])/3;
            float eye=px*m.m02()+py*m.m12()+pz*m.m22()+m.m32();
            int raw=Float.floatToRawIntBits(eye);int ordered=raw^((raw>>31)&0x7fffffff);
            sorted[n++]=((long)ordered<<32)|(t&0xffffffffL);
        }
        Arrays.sort(sorted,0,n);
        for(int k=0;k<n;k++){int j=(int)sorted[k]*3;indices.putInt(triangles[j]).putInt(triangles[j+1]).putInt(triangles[j+2]);}
        translucentCount=n*3;indices.flip();
        GL15.glBufferSubData(GL15.GL_ELEMENT_ARRAY_BUFFER,0L,indices);
    }
}
