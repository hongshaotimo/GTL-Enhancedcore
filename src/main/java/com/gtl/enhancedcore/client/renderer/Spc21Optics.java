package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
import com.gtl.enhancedcore.common.structure.Spc21Clock;
import com.gtl.enhancedcore.common.structure.Spc21Pose;
import com.mojang.blaze3d.platform.GlStateManager;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;

import java.io.IOException;
import java.nio.*;
import java.util.*;
import static com.gtl.enhancedcore.client.renderer.Spc21Mesh.*;

/** A single premultiplied field. Triangles from intersecting streams share the actual deformed view-depth order. */
final class Spc21Optics {
    private static final int POINT=24;
    private static final int WEST=TRACKS.indexOf("WestJet"),EAST=TRACKS.indexOf("EastJet"),FRONT=TRACKS.indexOf("Front");
    static final int PICKUP=TRACKS.indexOf("Pickup");
    record Stream(int g,int mat,int v,int vertices,int tri,int triangles,int channels){}
    private final ShmMesh gpu;
    private final Stream[] streams;
    private final float[] geom,vertexDepth;
    private final int[] indices;
    private final long[] sort,swap;
    private final int[] buckets=new int[2048];
    private final IntBuffer ebo;
    // Direct buffers allocated once per loaded model, released with the owning residency after resource reload.
    private final FloatBuffer wtA=BufferUtils.createFloatBuffer(DRIVE_COUNT*4),wtB=BufferUtils.createFloatBuffer(DRIVE_COUNT*4);
    private final FloatBuffer col=BufferUtils.createFloatBuffer(MATERIAL_COUNT*4),film=BufferUtils.createFloatBuffer(MATERIAL_COUNT*4);
    private final boolean[] show=new boolean[DRIVE_COUNT];
    private final float[][] weights=new float[DRIVE_COUNT][7];
    int activeMask,sortedTriangles,transparentTriangles,additiveTriangles;
    Spc21Optics(MachineUpload<?> batch,Spc21Mesh model,JsonArray arrays,byte[] raw)throws IOException {
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int nv=0,nt=0;
        var list=new ArrayList<Stream>();
        for(var entry:arrays){
            var a=entry.getAsJsonObject();int g=TRACKS.indexOf(a.get("group").getAsString());
            int mat=Arrays.asList(MATERIALS).indexOf(a.get("material").getAsString());
            int vertices=a.get("vertices").getAsInt(),tri=a.get("triangles").getAsInt();
            require(g>=0&&mat>=METALS&&vertices>0&&vertices<=120_000&&tri>0&&tri<=200_000,"field dimensions");
            list.add(new Stream(g,mat,nv,vertices,nt,tri,CHANNELS[g].length));
            nv=Math.addExact(nv,vertices);nt=Math.addExact(nt,tri);
        }
        require(list.size()==44&&nt==120936&&nv<=180_000,"complete optical topology");
        streams=list.toArray(Stream[]::new);indices=new int[nt*3];geom=new float[POINT*nv];
        vertexDepth=new float[nv];sort=new long[nt];swap=new long[nt];ebo=BufferUtils.createIntBuffer(nt*3);
        gpu=ShmMesh.aep(nv,nt*3,batch);
        var vbo=gpu.riftBytes().order(ByteOrder.LITTLE_ENDIAN);
        for(int j=0;j<streams.length;j++){
            var a=arrays.get(j).getAsJsonObject();var s=streams[j];int n=s.vertices();
            var morphs=a.getAsJsonArray("morphs");require(morphs.size()==s.channels(),"field buffer morph count");
            int[] p=new int[8];p[0]=span(a.getAsJsonArray("position3"),n*12,raw.length);
            int uv=span(a.getAsJsonArray("uv2"),n*8,raw.length);
            for(int c=0;c<s.channels();c++)p[c+1]=span(morphs.get(c).getAsJsonArray(),n*12,raw.length);
            int ix=span(a.getAsJsonArray("indices"),s.triangles()*12,raw.length);
            for(int k=0;k<n;k++){
                if((k&4095)==0)batch.check();
                int ptr=(s.v()+k)*POINT;
                // The authored optical surfaces have no texture-sampled UV. The opaque SHM UV never changes.
                require(b.getFloat(uv+k*8)==0&&b.getFloat(uv+k*8+4)==0,"optical UV assignment");
                for(int c=0;c<8;c++)for(int dim=0;dim<3;dim++){
                    float value=c<=s.channels()?b.getFloat(p[c]+k*12+dim*4):0;
                    require(Float.isFinite(value),"finite vertices");geom[ptr+c*3+dim]=value;
                }
                vbo.putFloat(geom[ptr]).putFloat(geom[ptr+1]).putFloat(geom[ptr+2]).putFloat(s.g()).putFloat(s.mat());
                for(int c=3;c<POINT;c++)vbo.putFloat(geom[ptr+c]);
            }
            for(int k=0;k<s.triangles()*3;k++){
                int index=b.getInt(ix+4*k);require(index>=0&&index<n,"field vertex index");
                indices[s.tri()*3+k]=s.v()+index;
            }
        }
        for(int i:indices)vbo.putInt(i);vbo.flip();
        for(int m=0;m<MATERIAL_COUNT;m++){col.put(model.colors[m]);film.put(model.film[m]);}
        col.flip();film.flip();
    }
    private static int span(JsonArray a,int suffix,int size)throws IOException {
        int p=a.get(0).getAsInt();require(a.get(1).getAsInt()==suffix&&p>=0&&p<=size-suffix,"field byte range");return p;
    }
    float[] key(int group){return weights[group];}
    void sample(Spc21Mesh model,Spc21Clock.Frame f){
        float authored=Math.clamp(f.authored(),0,227);
        int k=(int)authored,next=Math.min(227,k+1);float part=authored-k;
        activeMask=0;wtA.clear();wtB.clear();
        for(int g=0;g<DRIVE_COUNT;g++){
            var out=weights[g];var a=model.track[g][k];var b=model.track[g][next];
            for(int i=0;i<7;i++)out[i]=a[i]+(b[i]-a[i])*part;
            float active=0;
            if(g==WEST||g==EAST){
                // The exported stroke is already geometric. Match the current operating/releasing slide
                // and lerp the reach compensation with it; never apply the rigid transform to a jet.
                out[0]=Spc21Pose.stroke(g==WEST?1:2,f);out[3]=out[2]*out[0];
                active=Math.max(out[1],Math.max(out[4],out[5]));
            }else if(g==FRONT)active=out[1];
            else for(float a0:out)active=Math.max(active,a0);
            show[g]=active>.00001f;if(show[g])activeMask|=1<<g;
            wtA.put(out,0,4);wtB.put(out,4,3).put(0);
        }
        wtA.flip();wtB.flip();
    }
    /** Float-to-signed monotonic key, then exporter order when exact coplanar intersections tie. */
    static long depthKey(float depth,int triangle){
        int bits=Float.floatToIntBits(depth),swizzle=bits^((bits>>31)&0x7fff_ffff);
        return ((long)swizzle<<32)|(triangle&0xffff_ffffL);
    }
    void sortRaster(Matrix4f view){
        // Affine projection depth is the view-space z at the triangle centroid. The same
        // morph vertex is shared by every incident triangle; compute it once per active stream.
        final float dx=view.m02(),dy=view.m12(),dz=view.m22();
        int n=0; transparentTriangles=0; additiveTriangles=0;
        for(var stream:streams){
            if(!show[stream.g()])continue;var weights=key(stream.g());int nc=stream.channels();
            if(film.get(stream.mat()*4)>0)transparentTriangles+=stream.triangles();else additiveTriangles+=stream.triangles();
            for(int v=stream.v(),end=v+stream.vertices();v<end;v++){
                int p=v*POINT;
                float z=geom[p]*dx+geom[p+1]*dy+geom[p+2]*dz;
                for(int c=0;c<nc;c++){
                    int d=p+3*(c+1);
                    z+=weights[c]*(geom[d]*dx+geom[d+1]*dy+geom[d+2]*dz);
                }
                vertexDepth[v]=z;
            }
            for(int i=stream.tri(),end=i+stream.triangles();i<end;i++){
                int b=i*3;
                float z=(vertexDepth[indices[b]]+vertexDepth[indices[b+1]]+vertexDepth[indices[b+2]])/3f;
                sort[n++]=depthKey(z,i);
            }
        }
        sortTriangles(n);ebo.clear();
        for(int k=0;k<n;k++)ebo.put(indices,3*(int)sort[k],3);
        ebo.flip();sortedTriangles=n;
    }
    private void sortTriangles(int n) {
        if(n<256){Arrays.sort(sort,0,n);return;}
        long[] a=sort,b=swap;
        for(int bit=32;bit<64;bit+=11){
            int sign=bit==54?512:0;
            Arrays.fill(buckets,0);
            for(int j=0;j<n;j++)buckets[((int)(a[j]>>>bit)&2047)^sign]++;
            int total=0;
            for(int j=0;j<buckets.length;j++){int count=buckets[j];buckets[j]=total;total+=count;}
            for(int j=0;j<n;j++){long k=a[j];int v=((int)(k>>>bit)&2047)^sign;b[buckets[v]++]=k;}
            var c=a;a=b;b=c;
        }
        System.arraycopy(a,0,sort,0,n);
    }
    void submit(int tracksA,int tracksB,int mat,int tint){
        if(sortedTriangles==0)return;
        GL20.glUniform4fv(tracksA,wtA);GL20.glUniform4fv(tracksB,wtB);
        GL20.glUniform4fv(mat,col);GL20.glUniform4fv(tint,film);
        // Orphan and replace only this asset's own element store. No global render state or buffers
        // are taken over, and the approved vertices retain their original winding/morph channels.
        GlStateManager._glBindVertexArray(gpu.vao());
        GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER,ebo,GL15.GL_STREAM_DRAW);
        gpu.aepRange(0,ebo.remaining());
    }
}
