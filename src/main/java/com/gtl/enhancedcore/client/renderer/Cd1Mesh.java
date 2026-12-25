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

final class Cd1Mesh {

    static final String ROOT="models/formed/chemical_distort";

    static final String[] SOLID={"Housing","Feed","Recovery"},FIELD={"Intake0","Intake1","Intake2","Intake3","Intake4","Intake5","Intake6","Intake7","Separation0","Separation1","Separation2","Separation3","Separation4","Separation5","Separation6","Separation7","Throat"},METALS={"Steel","Nickel","Pearl","Slate","Oxide","Invar","Graphite","Seal","Brass","Copper","Ocean","Mint"};
    static final int FRAMES=401;

    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}

    record Field(ShmMesh mesh,int group,int mat,int[] ch){}

    record Sheet(int part,int first,float[] center){}

    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();final ArrayList<Sheet> sheets=new ArrayList<>();

    final ShmMesh[] bodies=new ShmMesh[3];

    final float[][][] positions=new float[2][FRAMES][3],rotations=new float[2][FRAMES][4],tracks=new float[17][FRAMES][28];

    final float[][][] weights=new float[1][17][14];final boolean[][] visible=new boolean[1][17],solidOn=new boolean[1][3];

    final Matrix4f[][] pose=new Matrix4f[1][3];final float[][] colors=new float[38][4]; final boolean[][] modes=new boolean[4][17];

    final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();long[] sorted;int nsorted;boolean[] layout;

    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("CD-1 "+msg);}

    private static float num(JsonArray a,int i) throws IOException {

        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;

    }

    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{

        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));

    }

    Cd1Mesh(MachineUpload<?> in) throws IOException {

        JsonObject d;

        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}

        require("CD-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20

             && "e89d2cddc5308e466e052cdc13b5e385d29f2e3698d66d25d15549d2cc944e33".equals(d.get("gridSha256").getAsString()),"mismatched revision");

        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==38,"material count");

        var ids=new HashMap<String,Integer>();

        for(int i=0;i<38;i++) ids.put(mats.get(i).getAsString(),i);

        for(int i=0;i<12;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");

        for(int k=0;k<17;k++){String parent=d.getAsJsonObject("effectParents").get(FIELD[k]).getAsString();require(parent.equals(parent(k)==1?"Feed":"Housing"),"field parent");}
        for(var a:pose)for(int j=0;j<a.length;j++)a[j]=new Matrix4f();

        for(var e:d.getAsJsonObject("film").entrySet()){var a=e.getValue().getAsJsonArray();int id=ids.get(e.getKey());for(int k=0;k<3;k++)colors[id][k]=num(a.get(0).getAsJsonArray(),k);colors[id][3]=num(a,1);}

        for(var e:d.getAsJsonObject("emissive").entrySet()){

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

                    require(m>=0&&(m<15||m==26),"fixture palette");if(m==26){for(int j=first;j<end;j+=3){float[] ctr=new float[3];for(int k=0;k<3;k++){int v=data.getInt(vertexBytes+4*(j+k));require(v>=0&&v<nv,"window index");for(int ax=0;ax<3;ax++)ctr[ax]+=data.getFloat(28*v+4*ax)/3f;}sheets.add(new Sheet(~solids.size(),j,ctr));}}solids.add(new Solid(mesh,g,m,first,count));

                }

                require(end==mesh.indexCount(),"unassigned physical triangles");

            }



            for(int g=0;g<2;g++){

                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"pump track");

                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);

                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);

                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");

            }

            require(s.read()==-1,"extra rigid payload");

        }

        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;

        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(6704105);require(raw.length==6704104,"field length");}

        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);

        for(int g=0;g<17;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");

            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==ft.getAsJsonObject(FIELD[g]).getAsJsonArray("channels").size()&&a.size()<=28,"optical channels");

                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}

        int triangles=0;

        for(var entry:f.getAsJsonArray("arrays")){

            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());

            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();

            require(g>=0&&mat>=0&&mat<38&&nv>0&&nv<=65536&&nt>0&&nt<=65536,"field segment");

            int p=slice(a.getAsJsonArray("position3"),nv*12,b),uv=slice(a.getAsJsonArray("uv2"),nv*8,b),idx=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int num=ma.size()/4;require(ma.size()==(g==16?12:28),"polar family");int[] di=new int[num];for(int i=0;i<num;i++)di[i]=slice(ma.get(4*i).getAsJsonArray(),nv*12,b);
            var mesh=ShmMesh.aep(nv,nt*3,in);var dest=mesh.riftBytes();for(int v=0;v<nv;v++){for(int i=0;i<3;i++)dest.putFloat(b.getFloat(p+v*12+i*4));for(int i=0;i<2;i++)dest.putFloat(b.getFloat(uv+v*8+i*4));for(int i=0;i<18;i++)dest.putFloat(i/2<num?b.getFloat(di[i/2]+12*v+4*(1+i%2)):0);dest.putFloat(0).putFloat(0).putFloat(1);}
            boolean film=mat==27||mat==36;int first=0;for(int j=0;j<nt;j++){float[] ctr=film?new float[3+2*num]:null;for(int k=0;k<3;k++){int v=b.getInt(idx+4*(j*3+k));require(v>=0&&v<nv,"vertex ref");dest.putInt(v);if(ctr!=null){for(int ax=0;ax<3;ax++)ctr[ax]+=b.getFloat(p+v*12+ax*4)/3;for(int k2=0;k2<num*2;k2++)ctr[3+k2]+=b.getFloat(di[k2/2]+12*v+4*(1+k2%2))/3;}}if(ctr!=null)sheets.add(new Sheet(fields.size(),first,ctr));first+=3;}
            dest.flip();fields.add(new Field(mesh,g,mat,new int[0]));triangles+=nt;
        }
        require(triangles==23904&&!sheets.isEmpty(),"triangle census");sorted=new long[sheets.size()];layout=new boolean[fields.size()];

    }

    private static void floats(DataInputStream in,float[][] out)throws IOException{

        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}

    }

    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{

        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;

    }



    int parent(int g){return 0;} // optics already include the rotating port pose.
    void sample(Matrix4f mv,com.gtl.enhancedcore.common.cd.Cd1Clock c,long t,float partial,boolean effects){
      float f=c.frame(t,partial),rot=c.angle(t,partial);int a=(int)f,b=Math.min(400,a+1);float u=f-a;
      pose[0][0].set(mv);for(int i=0;i<2;i++)pose[0][i+1].set(mv).translate(positions[i][0][0],positions[i][0][1],positions[i][0][2]).rotateX(i==0?rot:-rot);
      for(int g=0;g<17;g++){
        float[] w=weights[0][g];boolean throat=g==16;int pairs=throat?3:7;double residual=(rot-com.gtl.enhancedcore.common.cd.Cd1Clock.authored(f))*(g<8?1:g<16?-1:2);float co=(float)Math.cos(residual),si=(float)Math.sin(residual);
        // A field carries a position even with a closed gate. Do not display zero-radius axis-only geometry.
        float max=0;for(int i=0;i<pairs;i++){int k=4*i;float x=pair(g,a,b,u,k),y=pair(g,a,b,u,k+2);
          if(c.state()==com.gtl.enhancedcore.common.cd.Cd1Clock.DRAIN && c.source()<120 && (throat||i>0)){float src=c.source();int sf=(int)src,se=Math.min(400,sf+1);float val=(float)Math.hypot(pair(g,sf,se,src-sf,k),pair(g,sf,se,src-sf,k+2));int ref=throat?0:(i<=3?4:16);float gate=(float)Math.hypot(pair(g,sf,se,src-sf,ref),pair(g,sf,se,src-sf,ref+2));x*=Math.min(1,gate);y*=Math.min(1,gate);}
          w[2*i]=co*x-si*y;w[2*i+1]=si*x+co*y;if(throat||i>0)max=Math.max(max,Math.abs(x)+Math.abs(y));}
        visible[0][g]=effects&&c.state()!=0&&max>.00001f;
      }
    }
    float pair(int g,int a,int b,float u,int k){float aa=tracks[g][a][k]-tracks[g][a][k+1];return aa+(tracks[g][b][k]-tracks[g][b][k+1]-aa)*u;}
    void sortFilm(){

     int n=0,total=sheets.size();for(int v=0;v<1;v++)for(int i=0;i<total;i++){var sh=sheets.get(i);if(sh.part<0){var sb=solids.get(~sh.part);var a=sh.center;var m=pose[v][sb.group];int raw=Float.floatToRawIntBits(a[0]*m.m02()+a[1]*m.m12()+a[2]*m.m22()+m.m32());int ordered=raw^((raw>>31)&0x7fffffff);sorted[n++]=((long)ordered<<32)|i;continue;}var part=fields.get(sh.part);int g=part.group;if(!visible[v][g])continue;

       var w=weights[v][g];var a=sh.center;var m=pose[v][parent(g)];float x=a[0],y=a[1],z=a[2];

       for(int k=0;k<a.length-3;k+=2){float yy=a[k+3],zz=a[k+4];y+=yy*w[k]-zz*w[k+1];z+=zz*w[k]+yy*w[k+1];}
       int raw=Float.floatToRawIntBits(x*m.m02()+y*m.m12()+z*m.m22()+m.m32());int ordered=raw^((raw>>31)&0x7fffffff);sorted[n++]=((long)ordered<<32)|(i+v*total);}

     Arrays.sort(sorted,0,n);nsorted=n;

    }

}

