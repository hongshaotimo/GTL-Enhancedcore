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
final class Sal4Mesh {
    static final String ROOT="models/formed/suprachronal_assembly_line";
    static final String[] SOLID={"Housing","SweepA","SweepB","PressUp0","PressDown0","PressUp1","PressDown1","PressUp2","PressDown2","PressUp3","PressDown3","PressUp4","PressDown4","PressUp5","PressDown5","PressUp6","PressDown6","WingL","SlideL","WingR","SlideR"},FIELD={"Infeed","Outfeed","Lot0","Lot1","Lot2","Lot3","Lot4","Lot5","Lot6","Lot7","Writer0","Writer1","Writer2","Writer3","Writer4","Writer5","Writer6","Transit0","Transit1","Transit2","Transit3","Transit4","Transit5","Transit6","Transit7","EdgeA","EdgeB","FluxL","FluxR"},METALS={"Steel","Nickel","Slate","Graphite","Enamel","Bronze","Gun","Seal","Iris","Marine","Gold"};
    static final int FRAMES=1081;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat,int[] ch){}
    record Sheet(int part,int first,float[] center){}
    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();final ArrayList<Sheet> sheets=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[21];
    final float[][][] positions=new float[20][FRAMES][3],rotations=new float[20][FRAMES][4],tracks=new float[29][FRAMES][15];
    final float[][][] weights=new float[3][29][15];final boolean[][] visible=new boolean[3][29],solidOn=new boolean[3][21];
    final Matrix4f[][] pose=new Matrix4f[3][21];final float[][] colors=new float[21][4];
    final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();long[] sorted;int nsorted;boolean[] layout;
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("SAL-4 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Sal4Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("SAL-4".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "5895fa2c451973e92338382fb1cfd0fb491b8e51f08997cf9543a8ae8e70bc50".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==21,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<21;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<11;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        for(int k=0;k<29;k++){String parent=d.getAsJsonObject("effectParents").get(FIELD[k]).getAsString();require(parent.equals(k==25?"SweepA":k==26?"SweepB":"Housing"),"field parent");}
        for(var a:pose)for(int j=0;j<a.length;j++)a[j]=new Matrix4f();
        for(var e:d.getAsJsonObject("film").entrySet()){var a=e.getValue().getAsJsonArray();int id=ids.get(e.getKey());for(int k=0;k<3;k++)colors[id][k]=num(a.get(0).getAsJsonArray(),k);colors[id][3]=num(a,1);}
        for(var e:d.getAsJsonObject("emissive").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);
        }
        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){
            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==21&&s.readUnsignedShort()==1&&s.readUnsignedShort()==20,"invalid SHM header");
            for(int g=0;g<21;g++){
                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);
                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;
                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){
                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;
                    require(m>=0&&m<18,"fixture palette");solids.add(new Solid(mesh,g,m,first,count));
                }
                require(end==mesh.indexCount(),"unassigned physical triangles");
            }

            for(int g=0;g<20;g++){
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"pump track");
                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);
                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");
            }
            require(s.read()==-1,"extra rigid payload");
        }
        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(11496833);require(raw.length==11496832,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        for(int g=0;g<29;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");
            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==ft.getAsJsonObject(FIELD[g]).getAsJsonArray("channels").size()&&a.size()<=15,"optical channels");
                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=0&&mat<21&&nv>0&&nv<=65536&&nt>0&&nt<=65536,"field segment");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),norm=slice(a.getAsJsonArray("normal3"),nv*12,b),uv=slice(a.getAsJsonArray("uv2"),nv*8,b),idx=slice(a.getAsJsonArray("indices"),nt*12,b);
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
               int first=0;for(int tri:ts){float[] center=mat<18?null:new float[3*(ch.length+1)];for(int j=0;j<3;j++){int v=b.getInt(idx+4*(3*tri+j));dest.putInt(vs.get(v));
                 if(center!=null)for(int k=-1;k<ch.length;k++){int off=(k<0?p:delta[ch[k]])+12*v;for(int ax=0;ax<3;ax++)center[3*(k+1)+ax]+=b.getFloat(off+4*ax)/3;}}
                 if(center!=null)sheets.add(new Sheet(fields.size(),first,center));first+=3;}
               dest.flip();fields.add(new Field(mesh,g,mat,ch));triangles+=ts.size();
            }
        }
        require(triangles==34136&&!sheets.isEmpty(),"triangle census");sorted=new long[3*sheets.size()];layout=new boolean[fields.size()];
    }
    private static void floats(DataInputStream in,float[][] out)throws IOException{
        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }

    int parent(int g){return g==25?1:g==26?2:0;}
    static float seg(com.gtl.enhancedcore.common.sal.Sal4Clock c,int seg,double t){for(int i=0;i<8;i++){float a=c.age(i,t);if(a>=40*seg&&a<40*(seg+1))return c.lot(i,t);}return -1;}
    void sample(Matrix4f model,com.gtl.enhancedcore.common.sal.Sal4Site.State s,double t){
     for(int v=0;v<3;v++){
      var sl=v==1?s.left():s.right();int typ=v==0?0:sl.type();boolean inv=v>0&&(v==1?typ==2:typ==1);var c=v==0?s.host():sl.clock();
      var base=pose[v][0].set(model);if(inv)base.scale(-1,1,1);float body=c.frame(t);solidOn[v][0]=v==0;
      for(int g=1;g<21;g++){solidOn[v][g]=v==0?g<17:(typ==1?g==17||g==18:typ==2&&(g==19||g==20));if(!solidOn[v][g])continue;
        float f=(g>=3&&g<17)?c.station((g-3)/2,t):body;int i=(int)f,j=Math.min(i+1,1080);float u=f-i;
        float[] p=positions[g-1][i],q=positions[g-1][j],aa=rotations[g-1][i],bb=rotations[g-1][j];
        qa.set(aa[0],aa[1],aa[2],aa[3]);qb.set(bb[0],bb[1],bb[2],bb[3]);qa.slerp(qb,u);
        pose[v][g].set(base).translate(p[0]+(q[0]-p[0])*u,p[1]+(q[1]-p[1])*u,p[2]+(q[2]-p[2])*u).rotate(qa);
        if(g<=2)pose[v][g].rotateZ((float)Math.toRadians((g==1?1:-1)*c.bias(t)));}
      for(int g=0;g<29;g++){visible[v][g]=false;if(v==0?g>=27:typ==0||g!=(typ==1?27:28))continue;
        float f=g==0?seg(c,0,t):g==1?seg(c,7,t):g<10?c.lot(g-2,t):g<17?c.station(g-10,t):g<25?seg(c,g-17,t):body;
        if(f<0)continue;int i=(int)f,j=Math.min(i+1,1080);float u=f-i;float[] w=weights[v][g];
        for(int k=0;k<15;k++)w[k]=tracks[g][i][k]+(tracks[g][j][k]-tracks[g][i][k])*u;
        visible[v][g]=g>=2&&g<10?true:w[0]>0.000001f;}
     }
    }
    void sortFilm(){
     int n=0,total=sheets.size();for(int v=0;v<3;v++)for(int i=0;i<total;i++){var sh=sheets.get(i);var part=fields.get(sh.part);int g=part.group;if(!visible[v][g])continue;
       var w=weights[v][g];var a=sh.center;var m=pose[v][parent(g)];float x=a[0],y=a[1],z=a[2];
       for(int k=0;k<part.ch.length;k++){float q=w[part.ch[k]];x+=a[k*3+3]*q;y+=a[k*3+4]*q;z+=a[k*3+5]*q;}
       int raw=Float.floatToRawIntBits(x*m.m02()+y*m.m12()+z*m.m22()+m.m32());int ordered=raw^((raw>>31)&0x7fffffff);sorted[n++]=((long)ordered<<32)|(i+v*total);}
     Arrays.sort(sorted,0,n);nsorted=n;
    }
}
