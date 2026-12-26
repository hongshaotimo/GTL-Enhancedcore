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
final class Aio1Mesh {
    static final String ROOT="models/formed/advanced_integrated_ore_processor";
    static final String[] SOLID={"Housing","Left","Right","Track00","Track01","Track02","Track03","Track04","Track05","Track06","Track07","Track08","Track09","Track10","Track11","Track12","Track13","Track14","Track15","Track16","Track17","Track18","Track19","Track20","Track21","Track22","Track23","Track24","Track25","Track26","Track27","Track28","Track29","Track30","Track31","Track32","Track33","Track34","Track35","Track36","Track37","Track38","Track39","Track40","Track41","Track42","Track43","Track44","Track45","Track46","Track47","Track48","Track49","Track50","Track51","Track52","Track53","Track54","Track55","Track56","Track57","Track58","Track59","Track60","Track61","Track62","Track63"},FIELD={"Lot00","Lot01","Lot02","Lot03","Lot04","Lot05","Lot06","Lot07","Lot08","Lot09","Lot10","Lot11","Lot12","Lot13","Lot14","Lot15","Wash0","Wash1","Wash2"},METALS={"Steel","Nickel","Slate","Graphite","Enamel","Bronze","Gun","Seal","Iris","Marine","Ochre","Jasper","Orebody","Sand","Grit"};
    static final int FRAMES=401;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat){}
    final ArrayList<Solid> solids=new ArrayList<>();
    final ArrayList<Field> fields=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[67];
    final float[][][] positions=new float[66][FRAMES][3], rotations=new float[66][FRAMES][4];
    final Matrix4f[] pose=new Matrix4f[67]; {Arrays.setAll(pose,i->new Matrix4f());}
    final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();
    final float[][][] tracks=new float[19][FRAMES][11];
    final float[][] weights=new float[19][11], colors=new float[22][4],film=new float[3][3];
    final float[] filmX=new float[0],filmY=new float[0],filmZ=new float[0];
    final int[] filmIndices=new int[0];
    final long[] order=new long[0]; int filmCount=0;
    static final int TRANSPARENT=840; final int[] filmPart=new int[TRANSPARENT],filmStart=new int[TRANSPARENT];final float[] centres=new float[TRANSPARENT*36];final long[] sorted=new long[TRANSPARENT];int nfilm,visibleFilm;final boolean[] fieldLayout=new boolean[86];
    float oldX=Float.NaN,oldY,oldZ;
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("AIO-1 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Aio1Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("AIO-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "b605a5d53b9bd8b5a6fc190534403ddcf0c87a0f31adf347574272d38bff87dd".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==22,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<22;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<15;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        require(Objects.equals(ids.get("Water"),21),"pipe palette");
        for(var e:d.getAsJsonObject("emissive").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);
        }
        for(var e:d.getAsJsonObject("film").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); for(int j=0;j<3;j++)film[i-21][j]=num(a,j+1);colors[i][3]=num(a,1);
        }
        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){
            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==67&&s.readUnsignedShort()==1&&s.readUnsignedShort()==66,"invalid SHM header");
            for(int g=0;g<67;g++){
                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);
                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;
                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){
                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;
                    if(m<21)solids.add(new Solid(mesh,g,m,first,count));
                    for(int k=first;k<end;k+=3){
                        float x=0,y=0,z=0;
                        for(int j=0;j<3;j++){
                            int v=data.getInt(vertexBytes+(k+j)*4);require(v>=0&&v<nv&&(data.get(v*28+23)&255)==m,"bad material index");
                            if(m>=21){x+=data.getFloat(v*28);y+=data.getFloat(v*28+4);z+=data.getFloat(v*28+8);}
                        }
                        if(m>=21){require(g==0&&filmCount<order.length,"pipe triangles");int n=filmCount++;
                            filmIndices[n]=k;filmX[n]=x/3;filmY[n]=y/3;filmZ[n]=z/3;}
                    }
                }
                require(end==mesh.indexCount(),"unassigned physical triangles");
            }
            require(filmCount==order.length,"pipe triangle count");
            for(int g=0;g<66;g++){
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"pump track");
                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);
                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");
            }
            require(s.read()==-1,"extra rigid payload");
        }
        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(1685377);require(raw.length==1685376,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        for(int g=0;g<19;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");
            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==(g<16?11:3),"optical channels");
                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=11&&mat<=21&&nv>0&&nv<=32768&&nt>0&&nt<=32768,"field chunk");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),u=slice(a.getAsJsonArray("uv2"),nv*8,b),i=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()];
            require(delta.length==(g<16?11:3),"field morph count");
            for(int k=0;k<delta.length;k++)delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);
            var mesh=ShmMesh.syphon(nv,nt*3,in,11);var dest=mesh.riftBytes();
            for(int v=0;v<nv;v++){
                for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+v*12+4*j));
                for(int j=0;j<2;j++)dest.putFloat(b.getFloat(u+v*8+4*j));
                for(int k=0;k<11;k++)for(int j=0;j<3;j++)dest.putFloat(k<delta.length?b.getFloat(delta[k]+v*12+4*j):0);
            }
            for(int k=0;k<nt*3;k++){int v=b.getInt(i+k*4);require(v>=0&&v<nv,"field triangle");dest.putInt(v);}
            if(mat==21)for(int tri=0;tri<nt;tri++){int at=nfilm++;require(at<TRANSPARENT,"film census");filmStart[at]=3*tri;filmPart[at]=fields.size();for(int j=0;j<3;j++){int v=b.getInt(i+(tri*3+j)*4);for(int ch=-1;ch<delta.length;ch++){int off=(ch==-1?p:delta[ch])+v*12;for(int ax=0;ax<3;ax++)centres[at*36+(ch+1)*3+ax]+=b.getFloat(off+ax*4)/3f;}}}
            dest.flip();fields.add(new Field(mesh,g,mat));triangles+=nt;
        }
        require(fields.size()==86&&triangles==14096,"incomplete field");
    }
    private static void floats(DataInputStream in,float[][] out)throws IOException{
        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }
    static int lower(float f){return (int)Math.max(0,Math.min(400,f));}
    void sample(Matrix4f model,float physical,float feed,float stage,float elapsed,boolean wet){
        int i=lower(physical),j=Math.min(400,i+1);float t=physical-i;pose[0].set(model);
        for(int g=0;g<66;g++){float[] p=positions[g][i],q=positions[g][j],a=rotations[g][i],b=rotations[g][j];
            qa.set(a[0],a[1],a[2],a[3]);qb.set(b[0],b[1],b[2],b[3]);qa.slerp(qb,t);
            pose[g+1].set(model).translate(p[0]+(q[0]-p[0])*t,p[1]+(q[1]-p[1])*t,p[2]+(q[2]-p[2])*t).rotate(qa);}
        for(int g=0;g<19;g++){
            // A stopped inlet never spawns new ore. Already-visible lots finish their own authored route.
            boolean visible=g<16 || wet;float f=feed;
            if(elapsed>=0){if(g<16){float age=(feed-20-10*g+320)%160;visible=age>elapsed && elapsed<=96;}
                else if(feed<69+13*(g-16) || stage>=341+13*(g-16))visible=false;
                else f=stage;}
            int lo=lower(f),hi=Math.min(400,lo+1);float sub=f-lo;
            for(int c=0;c<11;c++){float v=tracks[g][lo][c];weights[g][c]=visible?v+(tracks[g][hi][c]-v)*sub:0;}}
    }
    boolean visible(int g){for(float v:weights[g])if(v>.000001f)return true;return false;}
    void sortFilm(Matrix4f m){
        float x=m.m02(),y=m.m12(),z=m.m22();
        int n=0;
        for(int i=0;i<nfilm;i++){var field=fields.get(filmPart[i]);if(!visible(field.group()))continue;float[] w=weights[field.group()];int k=i*36;float xx=centres[k],yy=centres[k+1],zz=centres[k+2];
            for(int j=0;j<11;j++){float a=w[j];xx+=a*centres[k+3+j*3];yy+=a*centres[k+4+j*3];zz+=a*centres[k+5+j*3];}int bits=Float.floatToRawIntBits(x*xx+y*yy+z*zz);int signed=bits^((bits>>31)&0x7fffffff);sorted[n++]=((long)signed<<32)|i;}
        Arrays.sort(sorted,0,n);visibleFilm=n;
    }
}
