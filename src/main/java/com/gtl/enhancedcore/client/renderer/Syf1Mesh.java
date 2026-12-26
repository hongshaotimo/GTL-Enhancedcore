package com.gtl.enhancedcore.client.renderer;

import com.google.gson.*;import com.gtl.enhancedcore.common.syf.Syf1Motion;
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
final class Syf1Mesh {
    static final String ROOT="models/formed/stellar_forge";
    static final String[] SOLID={"Housing","Inductor","Jaw00","Jaw01","Jaw02","Jaw03","Jaw04","Jaw05","Jaw06","Jaw07","Jaw08","Jaw09","Jaw10","Jaw11"},FIELD={"Photosphere","Loops","Bath","Draw","Igniter"};
    static final String[] METALS={"Steel","Nickel","Slate","Graphite","Enamel","Bronze","Gun","Seal","Iris","Marine"};static final int FRAMES=401;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat){}
    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();final Matrix4f[] pose=new Matrix4f[14];
    final float[][] weights=new float[5][5],colors=new float[21][4];ShmMesh film;float[] centres;int[] fi,grp;int count;long[] sorted;IntBuffer elements;
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("SYF-1 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Syf1Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("SYF-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "25a2efa096f2c9512d138ee5f050eafbbaff311e216a6acd9c993c97e58eae7d".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==21,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<21;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<10;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        for(int i=0;i<14;i++)pose[i]=new Matrix4f();require(d.get("machine").getAsString().equals("gtceu:stellar_forge")&&d.getAsJsonArray("anchors").size()==30,"revision/anchors");
        for(String k:FIELD)require(d.getAsJsonObject("effectParents").get(k).getAsString().equals("Housing"),"field parent");
        String[] emits={"sun","melt","core"};for(int i=0;i<3;i++)require(d.getAsJsonObject("emissionTextures").get(mats.get(14+i).getAsString()).getAsString().equals(emits[i]+".png"),"texture slots");
        for(var e:d.getAsJsonObject("emissive").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);
        }
        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){
            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==14&&s.readUnsignedShort()==1&&s.readUnsignedShort()==13,"invalid SHM header");
            for(int g=0;g<14;g++){
                var mesh=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);
                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;
                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){
                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;
                    solids.add(new Solid(mesh,g,m,first,count));
                    for(int k=first;k<end;k++){int v=data.getInt(vertexBytes+k*4);require(v>=0&&v<nv&&(data.get(v*28+23)&255)==m,"material index");}
                }
                require(end==mesh.indexCount(),"unassigned physical triangles");
            }

            for(int g=0;g<13;g++){
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"rig channel");
                require(s.readUnsignedShort()==FRAMES,"rig translation");double dx=Math.sin((g-1)*Math.PI/6),dz=Math.cos((g-1)*Math.PI/6);
                for(int k=0;k<FRAMES;k++){float jaw=g==0?0:Syf1Motion.at(k,1);require(Math.abs(s.readFloat()-dx*jaw)<.00001&&Math.abs(s.readFloat())<.00001&&Math.abs(s.readFloat()-dz*jaw)<.00001,"rig pose");}
                require(s.readUnsignedShort()==FRAMES,"rig quaternion");for(int k=0;k<FRAMES;k++){double a=g==0?Syf1Motion.at(k,0)*.5:0;float x=s.readFloat(),y=s.readFloat(),z=s.readFloat(),w=s.readFloat();require(Math.abs(x)<.00001&&Math.abs(z)<.00001&&Math.abs(Math.abs(y*Math.sin(a)+w*Math.cos(a))-1)<.00001,"rig axis");}
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"rig scale");
            }
            require(s.read()==-1,"extra rigid payload");
        }
        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(9390597);require(raw.length==9390596,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int nfv=0,nft=0;for(var v:f.getAsJsonArray("arrays")){var a=v.getAsJsonObject();if(ids.get(a.get("material").getAsString())>=18){nfv+=a.get("vertices").getAsInt();nft+=a.get("triangles").getAsInt();}}
        require(nft==87056,"transparent count");film=ShmMesh.syphon(nfv,nft*3,in,11);var out=film.riftBytes();int base=0;
        fi=new int[nft*3];grp=new int[nft];centres=new float[18*nft];sorted=new long[nft];elements=ByteBuffer.allocateDirect(nft*12).order(ByteOrder.nativeOrder()).asIntBuffer();
        for(int g=0,offset=2;g<5;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"field samples");
            int n=g==4?5:4;for(int k=0;k<FRAMES;k++){var a=keys.get(k).getAsJsonArray();require(a.size()==n,"field track count");for(int j=0;j<n;j++)require(Math.abs(num(a,j)-Syf1Motion.at(k,offset+j))<.000001,"track mismatch");}offset+=n;}
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=10&&mat<=20&&nv>0&&nv<=32768&&nt>0&&nt<=65536,"field chunk");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),u=slice(a.getAsJsonArray("uv2"),nv*8,b),i=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()];
            require(delta.length==(g==4?5:4),"field morph count");
            for(int k=0;k<delta.length;k++)delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);
            boolean transparent=mat>=18;
            ShmMesh mesh=transparent?film:ShmMesh.syphon(nv,nt*3,in,11);ByteBuffer dest=transparent?out:mesh.riftBytes();
            for(int v=0;v<nv;v++){for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+v*12+4*j));for(int j=0;j<2;j++)dest.putFloat(b.getFloat(u+v*8+4*j));
                for(int k=0;k<5;k++)for(int j=0;j<3;j++)dest.putFloat(k<delta.length?b.getFloat(delta[k]+v*12+4*j):0);
                dest.putFloat(g).putFloat(mat).putFloat(0);for(int k=6;k<11;k++)dest.putFloat(0).putFloat(0).putFloat(0);}
            for(int k=0;k<nt*3;k++){int v=b.getInt(i+k*4);require(v>=0&&v<nv,"field triangle");
                if(!transparent){dest.putInt(v);continue;}
                int tri=count+k/3;grp[tri]=g;fi[3*count+k]=v+base;
                for(int ch=0;ch<=delta.length;ch++){int off=(ch==0?p:delta[ch-1])+v*12;
                  for(int ax=0;ax<3;ax++)centres[tri*18+ch*3+ax]+=b.getFloat(off+ax*4)/3f;}
            }if(transparent){base+=nv;count+=nt;}else{dest.flip();fields.add(new Field(mesh,g,mat));}triangles+=nt;
        }
        require(triangles==183910&&count==nft&&base==nfv,"field census");for(int i:fi)out.putInt(i);out.flip();
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }
    void sample(Matrix4f m,com.gtl.enhancedcore.common.syf.Syf1Site.Clock clk,long tick,float pt){
        float a=clk==null?0:clk.sample(0,tick,pt),jaw=clk==null?1.68f:clk.sample(1,tick,pt);pose[0].set(m);pose[1].set(m).rotateY(a);
        for(int i=0;i<12;i++){double r=i*Math.PI/6;pose[2+i].set(m).translate((float)Math.sin(r)*jaw,0,(float)Math.cos(r)*jaw);}
        for(int g=0,k=2;g<5;g++)for(int j=0;j<(g==4?5:4);j++,k++)weights[g][j]=clk==null?0:clk.sample(k,tick,pt);
    }
    // One depth-sorted stream for all translucent arcs, including overlaps between independent
    // field groups. Stable radix sort of view-space centroids; never changes scene depth/alpha.
    long[] tmp;final int[] bins=new int[65536];
    void drawFilm(Matrix4f view){
        int n=0;float vx=view.m02(),vy=view.m12(),vz=view.m22();for(int i=0,k=0;i<count;i++,k+=18){int g=grp[i];float[] w=weights[g];if(w[0]<=.000001f)continue;
            float x=centres[k],y=centres[k+1],z=centres[k+2];for(int j=0,t=k+3;j<(g==4?5:4);j++,t+=3){x+=w[j]*centres[t];y+=w[j]*centres[t+1];z+=w[j]*centres[t+2];}
            int bits=Float.floatToRawIntBits(vx*x+vy*y+vz*z);int key=bits^((bits>>31)|0x80000000);sorted[n++]=((long)key<<32)|i;
        }
        if(n==0)return;if(tmp==null)tmp=new long[count];
        for(int pass=0;pass<2;pass++){int shift=32+16*pass;long[] src=pass==0?sorted:tmp,dst=pass==0?tmp:sorted;
          Arrays.fill(bins,0);for(int i=0;i<n;i++)bins[(int)(src[i]>>>shift)&65535]++;int p=0;for(int i=0;i<bins.length;i++){int k=bins[i];bins[i]=p;p+=k;}
          for(int i=0;i<n;i++)dst[bins[(int)(src[i]>>>shift)&65535]++]=src[i];}
        elements.clear();for(int i=0;i<n;i++){int t=(int)sorted[i]*3;elements.put(fi[t]).put(fi[t+1]).put(fi[t+2]);}elements.flip();
        com.mojang.blaze3d.platform.GlStateManager._glBindVertexArray(film.vao());org.lwjgl.opengl.GL15.glBufferData(34963,(long)12*n,org.lwjgl.opengl.GL15.GL_STREAM_DRAW);org.lwjgl.opengl.GL15.glBufferSubData(34963,0,elements);film.syphonRange(0,n*3);
    }
}