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
final class Pcp1Mesh {
    static final String ROOT="models/formed/petrochemical_plant";
    static final String[] SOLID={"Housing","West","East"},FIELD={"Draw00","Meniscus00","Feed00","Drop00","Draw01","Meniscus01","Feed01","Drop01","Draw02","Meniscus02","Feed02","Drop02","Draw03","Meniscus03","Feed03","Drop03","Draw04","Meniscus04","Feed04","Drop04","Draw05","Meniscus05","Feed05","Drop05","Draw06","Meniscus06","Feed06","Drop06","Draw07","Meniscus07","Feed07","Drop07","Draw08","Meniscus08","Feed08","Drop08","Draw09","Meniscus09","Feed09","Drop09","Draw10","Meniscus10","Feed10","Drop10","Draw11","Meniscus11","Feed11","Drop11","Steam0.0","Steam0.1","Steam1.0","Steam1.1","Steam2.0","Steam2.1","Cracker0","Glow0","Cracker1","Glow1","Cracker2","Glow2","Cracker3","Glow3","Cracker4","Glow4","Cracker5","Glow5","Cracker6","Glow6"},METALS={"Pearl","Ivory","Steel","Slate","Black","Dark","Azure","Gold","Aurum","Copper","Safety"};
    static final int FRAMES=1121;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat,int[] ch){}
    record Sheet(int part,int first,float[] center){}
    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();final ArrayList<Sheet> sheets=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[3];
    final float[][][] positions=new float[2][FRAMES][3],rotations=new float[2][FRAMES][4],tracks=new float[68][FRAMES][3];
    final float[][][] weights=new float[1][69][3];final boolean[][] visible=new boolean[1][69],solidOn=new boolean[1][3];
    final Matrix4f[][] pose=new Matrix4f[1][3];final float[][] colors=new float[23][4]; final boolean[][] modes=new boolean[4][17];
    final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();long[] sorted;int nsorted;boolean[] layout;
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("PCP-1 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Pcp1Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("PCP-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "235f91cfcba013ae468b97906c543e3c8d71f8866cd2533caaccaeef2ea765ae".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==23,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<23;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<11;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        for(int k=0;k<68;k++){String parent=d.getAsJsonObject("effectParents").get(FIELD[k]).getAsString();require(parent.equals("Housing"),"field parent");}
        for(var en:d.getAsJsonObject("emissionTint").entrySet()){int i=ids.get(en.getKey());var ar=en.getValue().getAsJsonArray();for(int j=0;j<3;j++)colors[i][j]=num(ar,j);colors[i][3]=1;}
        var clips=d.getAsJsonObject("modes"); require(clips.size()==4,"oil clips"); for(int i=0;i<4;i++){ var clip=clips.getAsJsonObject("gtceu:petrochemical_plant/petrochemical_plant_"+(i+1)); require(clip!=null&&clip.get("offset").getAsInt()==i*280&&clip.getAsJsonArray("millibuckets").size()==12,"oil mode index"); }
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
                    require(m>=0&&(m<=18||m==21),"fixture palette");
                    if(m!=21){solids.add(new Solid(mesh,g,m,first,count));continue;}
                    // Real thin glass is drawn and sorted together with the moving films, including in JEI and idle.
                    require(g==0,"static sight glass");var remap=new LinkedHashMap<Integer,Integer>();for(int j=0;j<count;j++){
                      int vi=data.getInt(vertexBytes+4*(first+j));require(vi>=0&&vi<nv,"glass index");remap.computeIfAbsent(vi,k->remap.size());}
                    var glass=ShmMesh.aep(remap.size(),count,in);var gb=glass.riftBytes();
                    for(int vi:remap.keySet()){for(int ax=0;ax<5;ax++)gb.putFloat(data.getFloat(vi*28+ax*4));for(int k=0;k<18;k++)gb.putFloat(0);gb.putFloat(0).putFloat(1).putFloat(0);}
                    for(int i=0;i<count;i+=3){var ctr=new float[3];for(int j=0;j<3;j++){int vi=data.getInt(vertexBytes+4*(first+i+j));gb.putInt(remap.get(vi));for(int ax=0;ax<3;ax++)ctr[ax]+=data.getFloat(28*vi+4*ax)/3;}
                      sheets.add(new Sheet(fields.size(),i,ctr));}gb.flip();fields.add(new Field(glass,68,m,new int[0]));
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
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(300385);require(raw.length==300384,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        for(int g=0;g<68;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");
            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==ft.getAsJsonObject(FIELD[g]).getAsJsonArray("channels").size()&&a.size()<=3,"optical channels");
                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=0&&mat<23&&nv>0&&nv<=65536&&nt>0&&nt<=65536,"field segment");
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
               int first=0;for(int tri:ts){float[] center=mat<19?null:new float[3*(ch.length+1)];for(int j=0;j<3;j++){int v=b.getInt(idx+4*(3*tri+j));dest.putInt(vs.get(v));
                 if(center!=null)for(int k=-1;k<ch.length;k++){int off=(k<0?p:delta[ch[k]])+12*v;for(int ax=0;ax<3;ax++)center[3*(k+1)+ax]+=b.getFloat(off+4*ax)/3;}}
                 if(center!=null)sheets.add(new Sheet(fields.size(),first,center));first+=3;}
               dest.flip();fields.add(new Field(mesh,g,mat,ch));triangles+=ts.size();
            }
        }
        require(triangles==7736&&!sheets.isEmpty(),"triangle census");sorted=new long[sheets.size()];layout=new boolean[fields.size()];
    }
    private static void floats(DataInputStream in,float[][] out)throws IOException{
        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }
    int parent(int g){return 0;}
    void sample(Matrix4f mv,com.gtl.enhancedcore.common.pcp.Pcp1Clock c,long t,float partial,boolean effects){
      float f=c.frame(t,partial);int a=(int)f,b=Math.min(280,a+1);float u=f-a,theta=c.angle(t,partial);
      pose[0][0].set(mv);for(int i=0;i<2;i++)pose[0][i+1].set(mv).translate(positions[i][0][0],positions[i][0][1],positions[i][0][2]).rotateY(i==0?theta:-theta);
      visible[0][68]=true;
      for(int g=0;g<68;g++){float[] w=weights[0][g];boolean oil=g<48;
        for(int k=0;k<3;k++){if(!oil){w[k]=tracks[g][a][k]+(tracks[g][b][k]-tracks[g][a][k])*u;continue;}
         float v=0;for(int i=0;i<4;i++){int off=i*280;float q=c.weight(i,t,partial);if(q>0)v+=q*(tracks[g][off+a][k]+(tracks[g][off+b][k]-tracks[g][off+a][k])*u);}w[k]=v;}
        // The ramp and paid state are independent. Unknown gas mixtures do not display an invented fluid level.
        visible[0][g]=effects&&c.state()!=0&&(oil?w[1]>.001f:g<54?w[0]>.001f:FIELD[g].startsWith("Cracker")?w[0]>.001f:w[1]>.001f);}
    }
    void sortFilm(){
     int n=0,total=sheets.size();for(int v=0;v<1;v++)for(int i=0;i<total;i++){var sh=sheets.get(i);var part=fields.get(sh.part);int g=part.group;if(!visible[v][g])continue;
       var w=weights[v][g];var a=sh.center;var m=pose[v][parent(g)];float x=a[0],y=a[1],z=a[2];
       for(int k=0;k<part.ch.length;k++){float q=w[part.ch[k]];x+=a[k*3+3]*q;y+=a[k*3+4]*q;z+=a[k*3+5]*q;}
       int raw=Float.floatToRawIntBits(x*m.m02()+y*m.m12()+z*m.m22()+m.m32());int ordered=raw^((raw>>31)&0x7fffffff);sorted[n++]=((long)ordered<<32)|(i+v*total);}
     Arrays.sort(sorted,0,n);nsorted=n;
    }
}
