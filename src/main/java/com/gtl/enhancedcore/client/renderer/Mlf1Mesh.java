package com.gtl.enhancedcore.client.renderer;

import com.google.gson.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.mlf.Mlf1Clock;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/** Authored six-body SHM1 + exact low-rank optical morph field. Decoder owns no GL handles. */
final class Mlf1Mesh {
    static final String ROOT="models/formed/mineral_liberation_flotation_complex";
    static final String[] SOLID={"Housing","MillWest","MillEast","Rotor0","Rotor1","Rotor2"};
    static final String[] METALS={"Gun","Nickel","Steel","Enamel","Seal","Green","Copper","Carbon","Blue","Ochre","Brass","Feed","Crystal","Slurry","Pulp","Aqua","Surge","Surf","Cream","OreFoam"};
    static final int FRAMES=321,MATERIAL_COUNT=23,GROUP_COUNT=56;
    private static final String TIMELINE_SHA="613431686cb2f01f37e6ce24fd86194b422f7afa6949bb090fba3669d6395480";
    private static final String FIELD_SHA="df115ffa56970367747745178d6b24bbbe13708d030dabf0fee9587154146042";
    private static final String SHM_SHA="6debbd4f41f7431e3902e4d365af94307b6ac30190c7df54378d7c54bbfa6dcd";
    private static final String COMPACT_SHA="c5ea8a9b659bfc64bd61eb07437050fe78a1638b13a277231ef854c36a5ca1af";
    private static final String GRID_SHA="cfa193928eb6f0117294a41f5a9a1eac7cedff701fa989b6d64fac6c6a65f526";

    record Solid(ShmMesh mesh,int group,int mat,int first,int count) {}
    static final class Field {
        final ShmMesh mesh;
        final int group,mat,n;
        final float[][] tracks;
        final float[] weights=new float[6];
        Field(ShmMesh mesh,int group,int mat,int n,float[][] tracks){
            this.mesh=mesh;this.group=group;this.mat=mat;this.n=n;this.tracks=tracks;
        }
        void sample(int a,int b,float u){
            for(int k=0;k<n;k++)weights[k]=tracks[a][k]+(tracks[b][k]-tracks[a][k])*u;
        }
    }
    final ArrayList<Solid> solids=new ArrayList<>();
    final ArrayList<Field> fields=new ArrayList<>();
    final float[][] colors=new float[MATERIAL_COUNT][4];
    final Matrix4f[] pose=new Matrix4f[SOLID.length];
    final boolean[] visible=new boolean[GROUP_COUNT];
    private final boolean[][] presence=new boolean[GROUP_COUNT][FRAMES];
    private final int[] firstFeed=new int[GROUP_COUNT];
    private final float[][][] positions=new float[5][FRAMES][3], rotations=new float[5][FRAMES][4];
    private final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();

    private static void require(boolean b,String msg) throws IOException{
        if(!b)throw new IOException("MLF-1 "+msg);
    }
    private static InputStream open(MachineUpload<?> in,String suffix)throws IOException {
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    private static String hash(byte[] src)throws IOException{
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(src));}
        catch(NoSuchAlgorithmException e){throw new IOException("Missing SHA-256",e);}
    }
    private static byte[] verified(MachineUpload<?> in,String suffix,String expected,int limit)throws IOException{
        byte[] b;
        try(InputStream s=open(in,suffix)){b=s.readNBytes(limit+1);}
        require(b.length<=limit&&hash(b).equals(expected),"asset mismatch "+suffix);
        in.check();return b;
    }
    private static float finite(float x)throws IOException{
        require(Float.isFinite(x),"non-finite sample");return x;
    }
    private static float num(JsonArray a,int i)throws IOException{return finite(a.get(i).getAsFloat());}
    private static DataInputStream unzip(byte[] compressed)throws IOException{
        return new DataInputStream(new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(compressed))));
    }
    private static void floats(DataInputStream in,float[][] out)throws IOException{
        for(var row:out)for(int k=0;k<row.length;k++)row[k]=finite(in.readFloat());
    }
    Mlf1Mesh(MachineUpload<?> in)throws IOException{
        var d=JsonParser.parseString(new String(verified(in,".timeline.json",TIMELINE_SHA,8<<20),StandardCharsets.UTF_8)).getAsJsonObject();
        require("MLF-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
            &&"gtl_enhancedcore:mineral_liberation_flotation_complex".equals(d.get("machine").getAsString())
            &&"gtl_enhancedcore:mineral_liberation_flotation".equals(d.get("recipeType").getAsString())
            &&GRID_SHA.equals(d.get("gridSha256").getAsString())&&SHM_SHA.equals(d.get("shmSha256").getAsString()),"revision/recipe binding");
        var materials=d.getAsJsonObject("materials");var mats=materials.getAsJsonArray("order");
        require(mats.size()==MATERIAL_COUNT,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<MATERIAL_COUNT;i++)ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<METALS.length;i++)require(Objects.equals(ids.get(METALS[i]),i),"base palette");
        for(var e:materials.getAsJsonObject("light").entrySet()){
            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();
            require(i>=METALS.length&&i<MATERIAL_COUNT,"light palette");
            for(int k=0;k<3;k++)colors[i][k]=num(a.get(0).getAsJsonArray(),k);colors[i][3]=num(a,1);
        }
        for(int i=0;i<pose.length;i++)pose[i]=new Matrix4f();
        var source=d.getAsJsonObject("field");
        require(FIELD_SHA.equals(source.get("sha256").getAsString()),"field revision");
        // The compact payload is deterministically generated from, and pinned to, both masters.
        // Verify all three so a resource-pack override cannot mix different revisions.
        verified(in,".field.gz",FIELD_SHA,16<<20);
        var fieldTracks=source.getAsJsonObject("tracks");
        require(fieldTracks.size()==GROUP_COUNT,"field group census");
        int fieldGroup=0;
        for(var e:fieldTracks.entrySet()){
            var entry=e.getValue().getAsJsonObject();
            var keys=entry.getAsJsonArray("keys");var channels=entry.getAsJsonArray("channels");
            require(keys.size()==FRAMES&&channels.size()<=14,"field timeline census");
            int first=FRAMES;
            for(int j=0;j<FRAMES;j++){
                var k=keys.get(j).getAsJsonArray();require(k.size()==channels.size(),"field key census");
                boolean used=false;
                for(int x=0;x<k.size();x++)used|=Math.abs(num(k,x))>1.e-6f;
                presence[fieldGroup][j]=used;
                if(used)first=Math.min(first,j);
            }
            require(first<FRAMES,"inactive authored group");
            firstFeed[fieldGroup++]=first;
        }
        try(var s=unzip(verified(in,".bin.gz",SHM_SHA,64<<20))){
            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==6&&s.readUnsignedShort()==1&&s.readUnsignedShort()==5,"SHM header");
            int triangles=0;
            for(int g=0;g<6;g++){
                in.check();var mesh=ShmMesh.read(s,in);int end=0;
                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){
                    var a=e.getAsJsonArray();
                    int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first&&m>=0&&m<MATERIAL_COUNT,"rigid material range");
                    solids.add(new Solid(mesh,g,m,first,count));end+=count;
                }
                require(end==mesh.indexCount(),"unassigned rigid triangle");triangles+=end/3;
            }
            require(triangles==100644,"rigid triangle census");
            for(int g=0;g<5;g++){
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"rigid track binding");
                require(s.readUnsignedShort()==FRAMES,"translation sample count");floats(s,positions[g]);
                require(s.readUnsignedShort()==FRAMES,"rotation sample count");floats(s,rotations[g]);
                for(var q:rotations[g]){
                    float n=q[0]*q[0]+q[1]*q[1]+q[2]*q[2]+q[3]*q[3];
                    require(Math.abs(n-1)<1.e-3f,"non-unit rotation");
                }
                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"rigid scale");
            }
            require(s.read()==-1,"extra SHM bytes");
        }
        try(var s=unzip(verified(in,".compact.gz",COMPACT_SHA,8<<20))){
            require(s.readInt()==0x4d4c4631&&s.readUnsignedShort()==1&&s.readUnsignedShort()==GROUP_COUNT,"compact field header");
            int count=s.readInt();
            require(count==221&&HexFormat.of().formatHex(s.readNBytes(32)).equals(TIMELINE_SHA)
                &&HexFormat.of().formatHex(s.readNBytes(32)).equals(FIELD_SHA),"compact field master hash");
            int triangles=0;
            int[] fieldTriangles=new int[GROUP_COUNT];
            for(int i=0;i<count;i++){
                in.check();
                int g=s.readUnsignedByte(),m=s.readUnsignedByte(),n=s.readUnsignedByte(),nv=s.readInt(),nt=s.readInt();
                require(g<GROUP_COUNT&&m<METALS.length&&n<=6&&nv>0&&nv<=65536&&nt>0&&nt<=65536,"compact dimensions");
                float[][] key=new float[FRAMES][n];floats(s,key);
                var mesh=ShmMesh.aep(nv,nt*3,in);var buf=mesh.riftBytes();
                require(buf.remaining()==nv*104+nt*12,"compact vertex layout");
                byte[] scratch=in.scratch();
                while(buf.hasRemaining()){
                    in.check();int len=Math.min(buf.remaining(),scratch.length);
                    s.readFully(scratch,0,len);buf.put(scratch,0,len);
                }
                buf.flip();fields.add(new Field(mesh,g,m,n,key));triangles+=nt;fieldTriangles[g]+=nt;
            }
            int j=0;
            for(String group:fieldTracks.keySet())
                require(fieldTriangles[j++]==d.getAsJsonObject("groups").getAsJsonObject(group).get("triangles").getAsInt(),"compact group count "+group);
            require(triangles==79356&&s.read()==-1,"compact triangle census");
        }
    }
    void sample(Matrix4f mv,Mlf1Clock c,long tick,float partial,boolean fx){
        float f=Math.max(0f,Math.min(320f,c.frame(tick,partial)));int a=(int)f,b=Math.min(320,a+1);float u=f-a;
        pose[0].set(mv);
        for(int g=0;g<5;g++){
            float[] p=positions[g][a],p1=positions[g][b],q=rotations[g][a],r=rotations[g][b];
            qa.set(q[0],q[1],q[2],q[3]);qb.set(r[0],r[1],r[2],r[3]);qa.slerp(qb,u);
            pose[g+1].set(mv).translate(p[0]+(p1[0]-p[0])*u,p[1]+(p1[1]-p[1])*u,p[2]+(p1[2]-p[2])*u).rotate(qa);
        }
        for(int g=0;g<GROUP_COUNT;g++)visible[g]=fx&&c.state()!=0&&c.mode()>0&&c.allowMaterial(firstFeed[g])
             &&(presence[g][a]||(u>0&&presence[g][b]));
        for(var field:fields)if(visible[field.group])field.sample(a,b,u);
    }
}
