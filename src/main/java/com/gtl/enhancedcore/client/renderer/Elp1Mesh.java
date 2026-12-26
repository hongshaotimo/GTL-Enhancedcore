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
final class Elp1Mesh {
    static final String ROOT="models/formed/engraving_laser_plant";
    static final String[] SOLID={"Housing","Stage","Wafer","Optics"},FIELD={"Exposure","Write"},METALS={"Steel","Nickel","Slate","Graphite","Enamel","Bronze","Gun","Seal","Iris","Marine","Wafer","Optic","Gold"};
    static final int FRAMES=281;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat){}
    final ArrayList<Solid> solids=new ArrayList<>();
    final ArrayList<Field> fields=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[4];final Matrix4f[] pose={new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f()};
    final float[][][] tracks=new float[2][FRAMES][46];final float[][] weights=new float[2][46],colors=new float[23][4];
    final int[] parents=new int[2];final float[] burn=new float[FRAMES];
    static final int TRANSPARENT=476; final int[] filmPart=new int[TRANSPARENT],filmStart=new int[TRANSPARENT];final float[] centres=new float[TRANSPARENT*6];final long[] sorted=new long[TRANSPARENT];int nfilm,visibleFilm;final boolean[] fieldLayout=new boolean[8];
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("ELP-1 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Elp1Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("ELP-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "8b7abd3d005cc0befdd009b91a8ee726d70958eb857f7c8c00af78bad3aaebcd".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==23,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<23;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<13;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        require(Objects.equals(ids.get("Ray"),22),"pipe palette");
        for(var e:d.getAsJsonObject("emissive").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);
        }
        for(var e:d.getAsJsonObject("film").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);
        }
        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){
            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==4&&s.readUnsignedShort()==1&&s.readUnsignedShort()==3,"invalid SHM header");
            for(int g=0;g<4;g++){
                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);
                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;
                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){
                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;
                    require(m>=0&&m<=20,"solid material");solids.add(new Solid(mesh,g,m,first,count));
                    for(int k=first;k<end;k++){int v=data.getInt(vertexBytes+k*4);require(v>=0&&v<nv&&(data.get(v*28+23)&255)==m,"bad SHM material");}
                }
                require(end==mesh.indexCount(),"unassigned physical triangles");
            }
            for(int g=0;g<3;g++){
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"rig parent");
                require(s.readUnsignedShort()==FRAMES,"translations");
                for(int i=0;i<FRAMES;i++){float x=s.readFloat(),y=s.readFloat(),z=s.readFloat();
                  require(Math.abs(y)<.00001 && Math.abs(x-(g==2?com.gtl.enhancedcore.common.elp.Elp1Motion.x(i):0))<.00001
                     && Math.abs(z-(g!=2?com.gtl.enhancedcore.common.elp.Elp1Motion.z(i):0))<.00001,"divergent rigid axis");}
                require(s.readUnsignedShort()==FRAMES,"rotations");for(int i=0;i<FRAMES;i++)
                  require(s.readFloat()==0&&s.readFloat()==0&&s.readFloat()==0&&s.readFloat()==1,"non-translating rig");
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");
            }
            require(s.read()==-1,"extra rigid payload");
        }
        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(246977);require(raw.length==246976,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        var ep=d.getAsJsonObject("effectParents");var exposure=d.getAsJsonObject("exposure");
        require(Math.abs(exposure.get("plane").getAsFloat()-25.6)<.001&&exposure.getAsJsonArray("strokes").size()==45&&d.getAsJsonArray("anchors").size()==11,"focal plane/anchors");
        for(int j=0;j<FRAMES;j++){var axis=exposure.getAsJsonArray("drive").get(j).getAsJsonArray();
          require(Math.abs(num(axis,0)-com.gtl.enhancedcore.common.elp.Elp1Motion.x(j))<.0001 &&
                  Math.abs(num(axis,1)+com.gtl.enhancedcore.common.elp.Elp1Motion.z(j))<.0001,"wafer-relative focus");burn[j]=num(exposure.getAsJsonArray("burn"),j);}
        for(int g=0;g<2;g++){parents[g]=java.util.List.of(SOLID).indexOf(ep.get(FIELD[g]).getAsString());require(parents[g]==(g==0?3:2),"optical parent");var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");
            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==(g==0?1:46),"optical channels");
                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=13&&mat<=22&&nv>0&&nv<=32768&&nt>0&&nt<=32768,"field chunk");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),u=slice(a.getAsJsonArray("uv2"),nv*8,b),i=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()];
            require(delta.length==(g==0?1:46),"field morph count");
            for(int k=0;k<delta.length;k++)delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);
            var mesh=ShmMesh.syphon(nv,nt*3,in,11);var dest=mesh.riftBytes();
            for(int v=0;v<nv;v++){
                for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+v*12+4*j));
                for(int j=0;j<2;j++)dest.putFloat(b.getFloat(u+v*8+4*j));
                int stroke=g==1?v/4:0;
                require(g==0||(nv==180&&nt==90),"write segment grouping");
                for(int j=0;j<3;j++)dest.putFloat(b.getFloat(delta[stroke]+v*12+4*j));
                for(int j=0;j<3;j++)dest.putFloat(g==1?b.getFloat(delta[45]+v*12+4*j):0);
                for(int k=2;k<11;k++)for(int j=0;j<3;j++)dest.putFloat(0);
                if(g==1)for(int k=0;k<45;k++)if(k!=stroke)for(int j=0;j<3;j++)require(b.getFloat(delta[k]+v*12+4*j)==0,"cross-stroke morph");
            }
            for(int k=0;k<nt*3;k++){int v=b.getInt(i+k*4);require(v>=0&&v<nv&&(g==0||v/4==k/6),"invalid field index");dest.putInt(v);}
            if(mat>=21)for(int tri=0;tri<nt;tri++){int at=nfilm++;require(at<TRANSPARENT&&g==0,"film census");filmStart[at]=3*tri;filmPart[at]=fields.size();for(int j=0;j<3;j++){int v=b.getInt(i+(tri*3+j)*4);for(int ch=0;ch<2;ch++){int off=(ch==0?p:delta[0])+v*12;for(int ax=0;ax<3;ax++)centres[at*6+ch*3+ax]+=b.getFloat(off+ax*4)/3f;}}}
            dest.flip();fields.add(new Field(mesh,g,mat));triangles+=nt;
        }
        require(fields.size()==8&&triangles==1064&&nfilm==TRANSPARENT,"incomplete field");
    }
    private static void floats(DataInputStream in,float[][] out)throws IOException{
        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }
    void sample(Matrix4f model,float frame,float x,float z){
       pose[0].set(model);pose[1].set(model).translate(0,0,z);pose[2].set(pose[1]);pose[3].set(model).translate(x,0,0);
       float f=Math.max(0,Math.min(280f,frame));int i=(int)f,j=Math.min(280,i+1);float t=f-i;
       for(int g=0;g<2;g++)for(int c=0;c<(g==0?1:46);c++){
          float a=tracks[g][i][c];weights[g][c]=a+(tracks[g][j][c]-a)*t;}
       // The authored gates are exactly zero for every carriage return; mixing between row endpoints never draws a connecting line.
       if(burn[i]==0&&burn[j]==0)weights[0][0]=0;
    }
    void sortFilm(Matrix4f m){
      float x=m.m02(),y=m.m12(),z=m.m22(),w=weights[0][0];int n=0;
      if(w>0)for(int i=0;i<nfilm;i++){int k=i*6;float xx=centres[k]+w*centres[k+3],yy=centres[k+1]+w*centres[k+4],zz=centres[k+2]+w*centres[k+5];
        int bits=Float.floatToRawIntBits(x*xx+y*yy+z*zz);int signed=bits^((bits>>31)&0x7fffffff);sorted[n++]=((long)signed<<32)|i;}
      Arrays.sort(sorted,0,n);visibleFilm=n;
    }
}
