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

final class Aal1Mesh {

    static final String ROOT="models/formed/advanced_assembly_line";

    static final String[] SOLID={"Housing","Upper0","Link0","Tool0","Upper1","Link1","Tool1","Upper2","Link2","Tool2","Upper3","Link3","Tool3"},FIELD={"Pallet0","Pallet1","Pallet2","Pallet3","Pallet4","Pallet5","Process0","Process1","Process2","Process3"},METALS={"Gun","Nickel","Steel","Enamel","Ink","Seal","Bronze","Copper","Carbon","Grid","Clay","Bisque","Space"};

    static final int FRAMES=1249;

    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}

    record Field(ShmMesh mesh,int group,int mat,int[] ch){}

    record Sheet(int part,int first,float[] center){}

    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();final ArrayList<Sheet> sheets=new ArrayList<>();

    final ShmMesh[] bodies=new ShmMesh[13];

    final float[][][] positions=new float[12][FRAMES][3],rotations=new float[12][FRAMES][4],tracks=new float[10][FRAMES][20];

    final float[][][] weights=new float[1][10][20];final boolean[][] visible=new boolean[1][10],solidOn=new boolean[1][20];

    final int[] parents=new int[10]; final Matrix4f[][] pose=new Matrix4f[1][20];final float[][] colors=new float[24][4]; final boolean[][] modes=new boolean[4][10];

    float fitDelta;final float[][] travel=new float[6][FRAMES];final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();long[] sorted;int nsorted;boolean[] layout;

    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("AAL-1 "+msg);}

    private static float num(JsonArray a,int i) throws IOException {

        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;

    }

    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{

        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));

    }

    Aal1Mesh(MachineUpload<?> in) throws IOException {

        JsonObject d,fit;try(var r=new InputStreamReader(open(in,".fit.json"),StandardCharsets.UTF_8)){fit=JsonParser.parseReader(r).getAsJsonObject();}
        for(int j=0;j<6;j++){var frac=fit.getAsJsonObject("travel").getAsJsonObject(FIELD[j]).getAsJsonArray("fraction");require(frac.size()==FRAMES,"length mapping");for(int i=0;i<FRAMES;i++)travel[j][i]=num(frac,i);}

        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}

        require("AAL-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20

             && "7c09e2028263a7c7a46ef0eb69dab36073ff42b6021b86e1c6ec2fcbaa2d6fdc".equals(d.get("gridSha256").getAsString()),"mismatched revision");

        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==24,"material count");

        var ids=new HashMap<String,Integer>();

        for(int i=0;i<24;i++) ids.put(mats.get(i).getAsString(),i);

        for(int i=0;i<13;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");

        for(int k=0;k<10;k++){parents[k]=List.of(SOLID).indexOf(d.getAsJsonObject("effectParents").get(FIELD[k]).getAsString());require(parents[k]>=0,"unknown field parent");}
        for(var a:pose)for(int j=0;j<a.length;j++)a[j]=new Matrix4f();

        for(var e:d.getAsJsonObject("film").entrySet()){var a=e.getValue().getAsJsonArray();int id=ids.get(e.getKey());for(int k=0;k<3;k++)colors[id][k]=num(a.get(0).getAsJsonArray(),k);colors[id][3]=num(a,1);}

        for(var e:d.getAsJsonObject("emissive").entrySet()){

            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();

            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);

        }

        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){

            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==13&&s.readUnsignedShort()==1&&s.readUnsignedShort()==12,"invalid SHM header");

            for(int g=0;g<13;g++){

                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);

                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;

                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){

                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();

                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;

                    require(m>=0&&m<24,"fixture palette");if(g!=0)solids.add(new Solid(mesh,g,m,first,count));else{int total=0;for(var part:fit.getAsJsonObject("housingIndices").entrySet()){
                       var spec=part.getValue().getAsJsonObject();int index=spec.get("index").getAsInt();if(index<first||index>=end)continue;int n=spec.get("count").getAsInt();String anchor=spec.get("anchor").getAsString();require(index+n<=end,"housing range");int h=switch(anchor){case "Conveyor"->13;case "Dock0"->14;case "Dock1"->15;default->16+Integer.parseInt(anchor.substring(5));};solids.add(new Solid(mesh,h,m,index,n));total+=n;}require(total==count,"unmapped housing");}

                }

                require(end==mesh.indexCount(),"unassigned physical triangles");

            }



            for(int g=0;g<12;g++){

                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"pump track");

                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);

                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);

                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");

            }

            require(s.read()==-1,"extra rigid payload");

        }

        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;

        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(28857177);require(raw.length==28857176,"field length");}

        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);

        for(int g=0;g<10;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");

            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==ft.getAsJsonObject(FIELD[g]).getAsJsonArray("channels").size()&&a.size()<=20,"optical channels");

                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}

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

            var batches=new LinkedHashMap<Integer,ArrayList<Integer>>();

            for(int t=0;t<nt;t++){int bits=0;for(int j=0;j<3;j++){int v=b.getInt(idx+(3*t+j)*4);require(v>=0&&v<nv,"index");bits|=mask[v];}

              require(Integer.bitCount(bits)<=6,"unrepresented additive channel");batches.computeIfAbsent(bits,k->new ArrayList<>()).add(t);}

            for(var en:batches.entrySet()){

               int bits=en.getKey();int[] ch=new int[Integer.bitCount(bits)];for(int j=0;bits!=0;j++){ch[j]=Integer.numberOfTrailingZeros(bits);bits&=bits-1;}

               var ts=en.getValue();var vs=new LinkedHashMap<Integer,Integer>();for(int tri:ts)for(int j=0;j<3;j++){int v=b.getInt(idx+(3*tri+j)*4);vs.computeIfAbsent(v,k->vs.size());}

               var mesh=ShmMesh.aep(vs.size(),ts.size()*3,in);var dest=mesh.riftBytes();

               for(int v:vs.keySet()){for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+12*v+4*j));for(int j=0;j<2;j++)dest.putFloat(b.getFloat(uv+8*v+4*j));

                 for(int k=0;k<6;k++)for(int j=0;j<3;j++)dest.putFloat(k<ch.length?b.getFloat(delta[ch[k]]+12*v+4*j):0);

                 for(int j=0;j<3;j++)dest.putFloat(j==1?1f:0f);}

               int first=0;for(int tri:ts){float[] center=mat<20?null:new float[3*(ch.length+1)];for(int j=0;j<3;j++){int v=b.getInt(idx+4*(3*tri+j));dest.putInt(vs.get(v));

                 if(center!=null)for(int k=-1;k<ch.length;k++){int off=(k<0?p:delta[ch[k]])+12*v;for(int ax=0;ax<3;ax++)center[3*(k+1)+ax]+=b.getFloat(off+4*ax)/3;}}

                 if(center!=null)sheets.add(new Sheet(fields.size(),first,center));first+=3;}

               dest.flip();fields.add(new Field(mesh,g,mat,ch));triangles+=ts.size();

            }

        }

        require(triangles==108254&&!sheets.isEmpty(),"triangle census");sorted=new long[sheets.size()];layout=new boolean[fields.size()];

    }

    private static void floats(DataInputStream in,float[][] out)throws IOException{

        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}

    }

    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{

        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;

    }



    int parent(int g){return g<6?0:16+g-6;}

    void sample(Matrix4f mv,com.gtl.enhancedcore.common.aal.Aal1Clock c,long t,float partial,boolean effects){

      float f=c.frame(t,partial);int a=(int)f,b=Math.min(FRAMES-1,a+1);float u=f-a;

      pose[0][0].set(mv);fitDelta=c.inputs()-64;for(int j=13;j<20;j++){float x=j==15?fitDelta:j>=16?(j-16)*fitDelta/3f:0;pose[0][j].set(mv).translate(x,0,0);}
      for(int i=0;i<12;i++){float[] pa=positions[i][a],pb=positions[i][b];q(qa,rotations[i][a]).slerp(q(qb,rotations[i][b]),u);
       pose[0][i+1].set(mv).translate(lerp(pa[0],pb[0],u)+(i/3)*fitDelta/3f,lerp(pa[1],pb[1],u),lerp(pa[2],pb[2],u)).rotate(qa);}
      for(int g=0;g<FIELD.length;g++){var w=weights[0][g];for(int k=0;k<w.length;k++)w[k]=lerp(tracks[g][a][k],tracks[g][b][k],u);
       if(g<6){w[0]+=fitDelta*lerp(travel[g][a],travel[g][b],u)/166f;visible[0][g]=c.showLane(g)&&w[2]>.00001f;}
       else visible[0][g]=effects&&c.state()!=0&&w[0]>.00001f;}
    }
    final Quaternionf stash=new Quaternionf();static float lerp(float a,float b,float u){return a+(b-a)*u;}
    static Quaternionf q(Quaternionf q,float[] v){return q.set(v[0],v[1],v[2],v[3]);}
    void sortFilm(){

     int n=0,total=sheets.size();for(int v=0;v<1;v++)for(int i=0;i<total;i++){var sh=sheets.get(i);var part=fields.get(sh.part);int g=part.group;if(!visible[v][g])continue;

       var w=weights[v][g];var a=sh.center;var m=pose[v][parent(g)];float x=a[0],y=a[1],z=a[2];

       for(int k=0;k<part.ch.length;k++){float q=w[part.ch[k]];x+=a[k*3+3]*q;y+=a[k*3+4]*q;z+=a[k*3+5]*q;}

       int raw=Float.floatToRawIntBits(x*m.m02()+y*m.m12()+z*m.m22()+m.m32());int ordered=raw^((raw>>31)&0x7fffffff);sorted[n++]=((long)ordered<<32)|(i+v*total);}

     Arrays.sort(sorted,0,n);nsorted=n;

    }

}

