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
final class Aec1Mesh {
    static final String ROOT="models/formed/antientropy_condensation_center";
    static final String[] SOLID={"Housing","TurbineL","Distributor","TurbineR","Separator"}, FIELD={"Vortex","Condensate","Sheath","Pulse0","Pulse1","Pulse2","Pulse3"};
    static final String[] METALS={"Steel","Nickel","Slate","Graphite","Enamel","Bronze","Gun","Seal","Iris","Marine"};
    static final int FRAMES=281;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat){}
    final ArrayList<Solid> solids=new ArrayList<>();
    final ArrayList<Field> fields=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[5];
    final float[][][] positions=new float[4][FRAMES][3], rotations=new float[4][FRAMES][4];
    final Matrix4f[] pose={new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f(),new Matrix4f()};
    final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();
    final float[][][] tracks=new float[7][FRAMES][11];
    final float[][] weights=new float[7][11], colors=new float[40][4],film=new float[3][3];
    final float[] filmX=new float[0],filmY=new float[0],filmZ=new float[0];
    final int[] filmIndices=new int[0];
    final long[] order=new long[0]; int filmCount=0;
    static final int TRANSPARENT=10044; final int[] filmPart=new int[TRANSPARENT],filmStart=new int[TRANSPARENT];final float[] centres=new float[TRANSPARENT*36];final long[] sorted=new long[TRANSPARENT];int nfilm,visibleFilm;final boolean[] fieldLayout=new boolean[36];
    float oldX=Float.NaN,oldY,oldZ;
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("AEC-1 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Aec1Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("AEC-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "4a5460fe4ed56844b5ff00853aab120afddc26c261e0a3ae81ee4615cc077d4f".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==40,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<40;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<10;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        require(Objects.equals(ids.get("Veil"),37)&&Objects.equals(ids.get("Mist"),39),"pipe palette");
        for(var e:d.getAsJsonObject("emissive").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);
        }
        for(var e:d.getAsJsonObject("film").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();
            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); for(int j=0;j<3;j++)film[i-37][j]=num(a,j+1);colors[i][3]=num(a,1);
        }
        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){
            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==5&&s.readUnsignedShort()==1&&s.readUnsignedShort()==4,"invalid SHM header");
            for(int g=0;g<5;g++){
                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);
                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;
                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){
                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;
                    if(m<37)solids.add(new Solid(mesh,g,m,first,count));
                    for(int k=first;k<end;k+=3){
                        float x=0,y=0,z=0;
                        for(int j=0;j<3;j++){
                            int v=data.getInt(vertexBytes+(k+j)*4);require(v>=0&&v<nv&&(data.get(v*28+23)&255)==m,"bad material index");
                            if(m>=37){x+=data.getFloat(v*28);y+=data.getFloat(v*28+4);z+=data.getFloat(v*28+8);}
                        }
                        if(m>=37){require(g==0&&filmCount<order.length,"pipe triangles");int n=filmCount++;
                            filmIndices[n]=k;filmX[n]=x/3;filmY[n]=y/3;filmZ[n]=z/3;}
                    }
                }
                require(end==mesh.indexCount(),"unassigned physical triangles");
            }
            require(filmCount==order.length,"pipe triangle count");
            for(int g=0;g<4;g++){
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"pump track");
                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);
                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");
            }
            require(s.read()==-1,"extra rigid payload");
        }
        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(9277329);require(raw.length==9277328,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        for(int g=0;g<7;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");
            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==(g<3?11:2),"optical channels");
                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=10&&mat<=39&&nv>0&&nv<=32768&&nt>0&&nt<=32768,"field chunk");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),u=slice(a.getAsJsonArray("uv2"),nv*8,b),i=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()];
            require(delta.length==(g<3?11:2),"field morph count");
            for(int k=0;k<delta.length;k++)delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);
            var mesh=ShmMesh.syphon(nv,nt*3,in,11);var dest=mesh.riftBytes();
            for(int v=0;v<nv;v++){
                for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+v*12+4*j));
                for(int j=0;j<2;j++)dest.putFloat(b.getFloat(u+v*8+4*j));
                for(int k=0;k<11;k++)for(int j=0;j<3;j++)dest.putFloat(k<delta.length?b.getFloat(delta[k]+v*12+4*j):0);
            }
            for(int k=0;k<nt*3;k++){int v=b.getInt(i+k*4);require(v>=0&&v<nv,"field triangle");dest.putInt(v);}
            if(mat>=37)for(int tri=0;tri<nt;tri++){int at=nfilm++;require(at<TRANSPARENT,"film census");filmStart[at]=3*tri;filmPart[at]=fields.size();for(int j=0;j<3;j++){int v=b.getInt(i+(tri*3+j)*4);for(int ch=-1;ch<delta.length;ch++){int off=(ch==-1?p:delta[ch])+v*12;for(int ax=0;ax<3;ax++)centres[at*36+(ch+1)*3+ax]+=b.getFloat(off+ax*4)/3f;}}}
            dest.flip();fields.add(new Field(mesh,g,mat));triangles+=nt;
        }
        require(fields.size()==36&&triangles==61236,"incomplete field");
    }
    private static void floats(DataInputStream in,float[][] out)throws IOException{
        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}
    }
    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{
        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;
    }
    void sample(Matrix4f model,float frame,float bias,float from,float blend){
        float f=Float.isFinite(frame)?Math.max(0,Math.min(280,frame)):0;int i=(int)f,j=Math.min(i+1,280);float t=f-i;
        pose[0].set(model);
        for(int g=0;g<4;g++){
            float[] p=positions[g][i],q=positions[g][j],a=rotations[g][i],b=rotations[g][j];
            qa.set(a[0],a[1],a[2],a[3]);qb.set(b[0],b[1],b[2],b[3]);qa.slerp(qb,t);
            pose[g+1].set(model).translate(p[0]+(q[0]-p[0])*t,p[1]+(q[1]-p[1])*t,p[2]+(q[2]-p[2])*t).rotate(qa); if(g==0||g==2)pose[g+1].rotateY((float)Math.toRadians(g==0?bias:-bias));else if(from>=0&&blend<1){float y=p[1]+(q[1]-p[1])*t,other=com.gtl.enhancedcore.common.aec.Aec1Motion.lift(from)*(g==1?1:-1);pose[g+1].translate(0,(other-y)*(1-blend),0);}
        }
        for(int g=0;g<7;g++)for(int c=0;c<11;c++){float a=tracks[g][i][c];weights[g][c]=a+(tracks[g][j][c]-a)*t;}
    }
    void softenOptics(float source,float fraction){
        if(!Float.isFinite(source)||source<0||!Float.isFinite(fraction)||fraction>=1)return;
        float f=Math.min(280,source);int lo=(int)f,hi=Math.min(280,lo+1);float partial=f-lo,k=Math.max(0,fraction);
        for(int g=0;g<7;g++)for(int c=0;c<11;c++){
            float a=tracks[g][lo][c],start=a+(tracks[g][hi][c]-a)*partial;
            weights[g][c]=start+k*(weights[g][c]-start);
        }
    }
    /** Orthographic and perspective eye-depth sorting; translation cancels from the comparison. */
    boolean visible(int g){return weights[g][1]>0.00001f;}
    void sortFilm(Matrix4f m){
        float x=m.m02(),y=m.m12(),z=m.m22();
        int n=0;
        for(int i=0;i<nfilm;i++){var field=fields.get(filmPart[i]);if(!visible(field.group()))continue;float[] w=weights[field.group()];int k=i*36;float xx=centres[k],yy=centres[k+1],zz=centres[k+2];
            for(int j=0;j<11;j++){float a=w[j];xx+=a*centres[k+3+j*3];yy+=a*centres[k+4+j*3];zz+=a*centres[k+5+j*3];}int bits=Float.floatToRawIntBits(x*xx+y*yy+z*zz);int signed=bits^((bits>>31)&0x7fffffff);sorted[n++]=((long)signed<<32)|i;}
        Arrays.sort(sorted,0,n);visibleFilm=n;
    }
}
