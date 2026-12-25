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

final class Avd1Mesh {

    static final String ROOT="models/formed/advanced_vacuum_drying_furnace";

    static final String[] SOLID={"Housing","Rake"},FIELD={"HeaterVac","RearVac","FeedVac","BedVac0","BedVac1","BedVac2","BedVac3","BedVac4","BedVac5","BedVac6","BedVac7","BedVac8","BedVac9","BedVac10","BedVac11","BedVac12","BedVac13","ProductVac0","ProductVac1","ProductVac2","ProductVac3","ProductVac4","ProductVac5","ProductVac6","ProductVac7","ProductVac8","ProductVac9","ProductVac10","ProductVac11","ProductVac12","ProductVac13","ProductVac14","ProductVac15","VaporVac0","VaporVac1","VaporVac2","VaporVac3","VaporVac4","VaporVac5","HeaterDry","RearDry","FeedDry0","FeedDry1","FeedDry2","FeedDry3","FeedDry4","BedDry0","BedDry1","BedDry2","BedDry3","BedDry4","BedDry5","BedDry6","BedDry7","BedDry8","BedDry9","BedDry10","BedDry11","BedDry12","BedDry13","ProductDry0","ProductDry1","ProductDry2","ProductDry3","ProductDry4","ProductDry5","ProductDry6","ProductDry7","ProductDry8","ProductDry9","ProductDry10","ProductDry11","ProductDry12","ProductDry13","ProductDry14","ProductDry15","VaporDry0","VaporDry1","VaporDry2","VaporDry3","VaporDry4","VaporDry5"},METALS={"Gun","Nickel","Steel","Enamel","Red","Seal","Bronze","Copper","Gold","Carbon","Slurry","Cake","Clay","Zeolite","Ore"};
    static final int FRAMES=1441;

    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}

    record Field(ShmMesh mesh,int group,int mat,int[] ch){}

    record Sheet(int part,int first,float[] center){}

    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();final ArrayList<Sheet> sheets=new ArrayList<>();

    final ShmMesh[] bodies=new ShmMesh[2];

    final float[][][] positions=new float[1][FRAMES][3],rotations=new float[1][FRAMES][4],tracks=new float[82][FRAMES][6];

    final float[][][] weights=new float[1][82][6];final boolean[][] visible=new boolean[1][82],solidOn=new boolean[1][2];

    final Matrix4f[][] pose=new Matrix4f[1][2];final float[][] colors=new float[27][4]; final boolean[][] modes=new boolean[4][82];

    final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();long[] sorted;int nsorted;boolean[] layout;

    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("AVD-1 "+msg);}

    private static float num(JsonArray a,int i) throws IOException {

        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;

    }

    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{

        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));

    }

    Avd1Mesh(MachineUpload<?> in) throws IOException {

        JsonObject d;

        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}

        require("AVD-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20

             && "52eeda3f36d30cc8752d49cb3354f1736606a3a400fc4e843f64bf0ad5aa7cbc".equals(d.get("gridSha256").getAsString()),"mismatched revision");

        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==27,"material count");

        var ids=new HashMap<String,Integer>();

        for(int i=0;i<27;i++) ids.put(mats.get(i).getAsString(),i);

        for(int i=0;i<15;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");

        for(int k=0;k<82;k++){String parent=d.getAsJsonObject("effectParents").get(FIELD[k]).getAsString();require(parent.equals(parent(k)==1?"Rake":"Housing"),"field parent");}
        for(var a:pose)for(int j=0;j<a.length;j++)a[j]=new Matrix4f();

        for(var e:d.getAsJsonObject("film").entrySet()){var a=e.getValue().getAsJsonArray();int id=ids.get(e.getKey());for(int k=0;k<3;k++)colors[id][k]=num(a.get(0).getAsJsonArray(),k);colors[id][3]=num(a,1);}

        for(var e:d.getAsJsonObject("emissive").entrySet()){

            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();

            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);

        }

        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){

            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==2&&s.readUnsignedShort()==1&&s.readUnsignedShort()==1,"invalid SHM header");

            for(int g=0;g<2;g++){

                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);

                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;

                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){

                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();

                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;

                    require(m>=0&&m<=23,"fixture palette");if(m==23){for(int j=first;j<end;j+=3){float[] ctr=new float[3];for(int k=0;k<3;k++){int v=data.getInt(vertexBytes+4*(j+k));require(v>=0&&v<nv,"window index");for(int ax=0;ax<3;ax++)ctr[ax]+=data.getFloat(28*v+4*ax)/3f;}sheets.add(new Sheet(~solids.size(),j,ctr));}}solids.add(new Solid(mesh,g,m,first,count));

                }

                require(end==mesh.indexCount(),"unassigned physical triangles");

            }



            for(int g=0;g<1;g++){

                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"pump track");

                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);

                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);

                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");

            }

            require(s.read()==-1,"extra rigid payload");

        }

        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;

        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(3015873);require(raw.length==3015872,"field length");}

        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);

        for(int g=0;g<82;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");

            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==ft.getAsJsonObject(FIELD[g]).getAsJsonArray("channels").size()&&a.size()<=6,"optical channels");

                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}

        int triangles=0;

        for(var entry:f.getAsJsonArray("arrays")){

            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());

            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();

            require(g>=0&&mat>=0&&mat<27&&nv>0&&nv<=65536&&nt>0&&nt<=65536,"field segment");

            int norm=slice(a.getAsJsonArray("normal3"),nv*12,b);int p=slice(a.getAsJsonArray("position3"),nv*12,b),uv=slice(a.getAsJsonArray("uv2"),nv*8,b),idx=slice(a.getAsJsonArray("indices"),nt*12,b);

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

                 for(int j=0;j<3;j++)dest.putFloat(b.getFloat(norm+12*v+4*j));}

               int first=0;for(int tri:ts){float[] center=mat<23?null:new float[3*(ch.length+1)];for(int j=0;j<3;j++){int v=b.getInt(idx+4*(3*tri+j));dest.putInt(vs.get(v));

                 if(center!=null)for(int k=-1;k<ch.length;k++){int off=(k<0?p:delta[ch[k]])+12*v;for(int ax=0;ax<3;ax++)center[3*(k+1)+ax]+=b.getFloat(off+4*ax)/3;}}

                 if(center!=null)sheets.add(new Sheet(fields.size(),first,center));first+=3;}

               dest.flip();fields.add(new Field(mesh,g,mat,ch));triangles+=ts.size();

            }

        }

        require(triangles==16352&&!sheets.isEmpty(),"triangle census");sorted=new long[sheets.size()];layout=new boolean[fields.size()];

    }

    private static void floats(DataInputStream in,float[][] out)throws IOException{

        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}

    }

    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{

        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;

    }



    static float intensity(int g,float[] v){
       String n=FIELD[g];return n.startsWith("Product")?v[1]:n.startsWith("Bed")?Math.max(v[0],v[1]):v[0];}
    int parent(int g){return FIELD[g].startsWith("Heater")?1:0;}

    void sample(Matrix4f mv,com.gtl.enhancedcore.common.avd.Avd1Clock c,long t,float partial,boolean effects){

      int offset=(c.mode()&1)*720;float f=offset+c.frame(t,partial);int a=(int)f,b=Math.min(FRAMES-1,a+1);float u=f-a;

      pose[0][0].set(mv);pose[0][1].set(mv).translate(positions[0][0][0],positions[0][0][1],positions[0][0][2]).rotateX(c.angle(t,partial));

      for(int g=0;g<82;g++){float[] w=weights[0][g];float hi=0,primed=1;
         // A quick stop must never populate a downstream pipe or collector that has not yet received condensate.
         if(c.state()==com.gtl.enhancedcore.common.avd.Avd1Clock.DRAIN && c.source()<240){float sf=c.source()+offset;int s=(int)sf;float mix=sf-s;float srcMax=intensity(g,tracks[g][s])*(1-mix)+intensity(g,tracks[g][Math.min(FRAMES-1,s+1)])*mix,refMax=intensity(g,tracks[g][400+offset]);primed=refMax>.00001f?Math.min(1,srcMax/refMax):srcMax>.00001f?1:0;}
         for(int k=0;k<w.length;k++){

         w[k]=tracks[g][a][k]+(tracks[g][b][k]-tracks[g][a][k])*u;

         if(c.state()==com.gtl.enhancedcore.common.avd.Avd1Clock.DRAIN){

            float sf=c.source()+offset;int s=(int)sf;float prev=tracks[g][s][k]+(tracks[g][Math.min(FRAMES-1,s+1)][k]-tracks[g][s][k])*(sf-s);w[k]=Math.max(0,Math.min(1,primed*w[k]+(prev-primed*tracks[g][400+offset][k])*Math.max(0,1-c.age(t,partial)/16)));}

         hi=Math.max(hi,w[k]);}boolean work=FIELD[g].startsWith("Bed")||FIELD[g].startsWith("Feed")||FIELD[g].startsWith("Product");visible[0][g]=c.state()!=0 && intensity(g,w)>.00001f && effects && (c.mode()<2||FIELD[g].startsWith("Heater")||FIELD[g].startsWith("Rear"));}

    }

    void sortFilm(){

     int n=0,total=sheets.size();for(int v=0;v<1;v++)for(int i=0;i<total;i++){var sh=sheets.get(i);if(sh.part<0){var sb=solids.get(~sh.part);var a=sh.center;var m=pose[v][sb.group];int raw=Float.floatToRawIntBits(a[0]*m.m02()+a[1]*m.m12()+a[2]*m.m22()+m.m32());int ordered=raw^((raw>>31)&0x7fffffff);sorted[n++]=((long)ordered<<32)|i;continue;}var part=fields.get(sh.part);int g=part.group;if(!visible[v][g])continue;

       var w=weights[v][g];var a=sh.center;var m=pose[v][parent(g)];float x=a[0],y=a[1],z=a[2];

       for(int k=0;k<part.ch.length;k++){float q=w[part.ch[k]];x+=a[k*3+3]*q;y+=a[k*3+4]*q;z+=a[k*3+5]*q;}

       int raw=Float.floatToRawIntBits(x*m.m02()+y*m.m12()+z*m.m22()+m.m32());int ordered=raw^((raw>>31)&0x7fffffff);sorted[n++]=((long)ordered<<32)|(i+v*total);}

     Arrays.sort(sorted,0,n);nsorted=n;

    }

}

