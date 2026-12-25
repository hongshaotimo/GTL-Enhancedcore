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
final class Are1Mesh {
    static final String ROOT="models/formed/advanced_rare_earth_centrifugal";
    static final String[] SOLID={"Housing","Rotor","Nose"},FIELD={"Powder00","Powder01","Powder02","Powder03","Powder04","Powder05","Powder06","Powder07","Powder08","Powder09","Receipt"};
    static final String[] METALS={"Steel","Nickel","Slate","Graphite","Enamel","Bronze","Gun","Seal","Iris","Marine"};
    static final int FRAMES=281;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Field(ShmMesh mesh,int group,int mat){}
    final ArrayList<Solid> solids=new ArrayList<>();
    final ArrayList<Field> fields=new ArrayList<>();
    final ShmMesh[] bodies=new ShmMesh[3];
    final float[][][] positions=new float[2][FRAMES][3], rotations=new float[2][FRAMES][4], tracks=new float[11][FRAMES][18];
    final Matrix4f[] pose={new Matrix4f(),new Matrix4f(),new Matrix4f()};
    final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();
    final float[][] weights=new float[11][18],colors=new float[15][4];
    final int[] parents=new int[11];
    final boolean[] fieldLayout=new boolean[31];
    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("ARE-1 "+msg);}
    private static float num(JsonArray a,int i) throws IOException {
        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;
    }
    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{
        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));
    }
    Are1Mesh(MachineUpload<?> in) throws IOException {
        JsonObject d;
        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
        require("ARE-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20
             && "8db1588d38b00109889b853be1d0ead74ecd724fa3fa1e70f0763e8d2477b907".equals(d.get("gridSha256").getAsString()),"mismatched revision");
        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==15,"material count");
        var ids=new HashMap<String,Integer>();
        for(int i=0;i<15;i++) ids.put(mats.get(i).getAsString(),i);
        for(int i=0;i<10;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");
        require(d.getAsJsonObject("film").size()==0 && d.get("machine").getAsString().equals("gtceu:advanced_rare_earth_centrifugal"),"palette/revision");
        for(int g=0;g<11;g++){parents[g]=List.of(SOLID).indexOf(d.getAsJsonObject("effectParents").get(FIELD[g]).getAsString());require(parents[g]==(g<10?1:0),"field parent");}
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
                    solids.add(new Solid(mesh,g,m,first,count));
                    for(int k=first;k<end;k++){int v=data.getInt(vertexBytes+k*4);require(v>=0&&v<nv&&(data.get(v*28+23)&255)==m,"material index");}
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
        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(3284681);require(raw.length==3284680,"field length");}
        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        for(int g=0;g<11;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");
            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==(g<10?18:17),"optical channels");
                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}
        int triangles=0;
        for(var entry:f.getAsJsonArray("arrays")){
            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());
            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
            require(g>=0&&mat>=10&&mat<15&&nv>0&&nv<=32768&&nt>0&&nt<=32768,"field chunk");
            int p=slice(a.getAsJsonArray("position3"),nv*12,b),u=slice(a.getAsJsonArray("uv2"),nv*8,b),i=slice(a.getAsJsonArray("indices"),nt*12,b);
            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()];
            require(delta.length==(g<10?18:17),"field morph count");
            for(int k=0;k<delta.length;k++)delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);
            var mesh=ShmMesh.syphon(2*nv,nt*3,in,11);var dest=mesh.riftBytes();
            for(int v=0;v<nv;v++){
                for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+v*12+4*j));
                for(int j=0;j<2;j++)dest.putFloat(b.getFloat(u+v*8+4*j));
                for(int k=0;k<18;k++)for(int j=0;j<3;j++)dest.putFloat(k<delta.length?b.getFloat(delta[k]+v*12+4*j):0);
                for(int pad=59;pad<76;pad++)dest.putFloat(0);
            }
            for(int k=0;k<nt*3;k++){int v=b.getInt(i+k*4);require(v>=0&&v<nv,"field triangle");dest.putInt(v);}
            dest.flip();fields.add(new Field(mesh,g,mat));triangles+=nt;
        }
        require(fields.size()==31&&triangles==17038,"incomplete field");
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
        for(int g=0;g<2;g++){
            float[] p=positions[g][i],q=positions[g][j],a=rotations[g][i],b=rotations[g][j];
            qa.set(a[0],a[1],a[2],a[3]);qb.set(b[0],b[1],b[2],b[3]);qa.slerp(qb,t);
            pose[g+1].set(model).translate(p[0]+(q[0]-p[0])*t,p[1]+(q[1]-p[1])*t,p[2]+(q[2]-p[2])*t).rotate(qa); pose[g+1].rotate((float)Math.toRadians(g==0?bias:-.5f*bias),0,.42261826f,.90630779f);
        }
        for(int g=0;g<11;g++)for(int c=0;c<18;c++){float a=tracks[g][i][c];weights[g][c]=a+(tracks[g][j][c]-a)*t;}
    }
    /** Continue only already-launched packets on a mid-loop stop. A packet completes its own
     * authored 40-tick radial route at zero spread; a stopped feeder never respawns it from the centre. */
    void optics(float frame,float bias,float source,float blend,boolean show){
        if(!show)return;
        if(frame>=220 && source>=0){
            float rate=source<60?Math.max(0,Math.min(1,(source-20)/40)):source<220?1:Math.max(0,Math.min(1,(260-source)/40));
            float elapsed=Math.max(0,frame-(260-40*rate));
            for(int g=0;g<10;g++){
                float age=((source-60+4*g)%40+40)%40;
                int lo=Math.min(280,(int)source),hi=Math.min(280,lo+1);float sum=0,t=source-lo;
                for(int k=9;k<18;k++)sum+=tracks[g][lo][k]*(1-t)+tracks[g][hi][k]*t;
                if(sum<.000001f || age+elapsed>=39){Arrays.fill(weights[g],0);continue;}
                float f=60+((source-60+elapsed)%160+160)%160;lo=(int)f;hi=lo+1;t=f-lo;
                for(int k=0;k<18;k++)weights[g][k]=tracks[g][lo][k]*(1-t)+tracks[g][hi][k]*t;
            }
        }
        if(Math.abs(bias)>0.0001f){
           // The authored receipt curve is a discharge-angle sensor. Account for retained shaft angle
           // after interruptions, without applying any spatial rotor transform to the stationary boxes.
           double rot=Math.toRadians(com.gtl.enhancedcore.common.are.Are1Motion.degrees(frame)+bias);
           double gate=ease((frame-50)/10)*ease((257-frame)/10);
           double bend=.036*(30.32-9)-.00031*(30.32-9)*(30.32-9);
           for(int j=0;j<17;j++){double x=(1+Math.cos(10*(Math.PI/10+bend-j*Math.PI*2/17-rot)))*.5;
               weights[10][j]=(float)(gate*(.15+.85*x*x));}
        }
    }
    static double ease(double u){u=Math.max(0,Math.min(1,u));return u*u*(3-2*u);}
    boolean visible(int g){for(int c=(g==10?0:9);c<(g==10?17:18);c++)if(weights[g][c]>1.e-6f)return true;return false;}
    /** Two 152-byte allocator slots form one 304-byte vertex. 54 exact float32 morph coefficients
     * are packed across 14 vec4 attributes (using <= GL3.3 guaranteed 16 attributes). */
    void drawField(int i){var mesh=fields.get(i).mesh();
        if(!fieldLayout[i]){
            com.mojang.blaze3d.platform.GlStateManager._glBindVertexArray(mesh.vao());
            int prev=org.lwjgl.opengl.GL11.glGetInteger(34964),vbo=org.lwjgl.opengl.GL20.glGetVertexAttribi(0,34975);
            com.mojang.blaze3d.platform.GlStateManager._glBindBuffer(34962,vbo);
            for(int n=0;n<16;n++){int count=n==0?3:n==1?2:4;long off=n==0?0:n==1?12:20L+16L*(n-2);
                org.lwjgl.opengl.GL20.glVertexAttribPointer(n,count,5126,false,304,off);org.lwjgl.opengl.GL20.glEnableVertexAttribArray(n);}
            com.mojang.blaze3d.platform.GlStateManager._glBindBuffer(34962,prev);fieldLayout[i]=true;
        }
        mesh.riftRange(0,mesh.indexCount());}
}
