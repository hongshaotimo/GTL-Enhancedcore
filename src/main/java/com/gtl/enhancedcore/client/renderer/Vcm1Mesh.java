package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.PackedShm;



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

final class Vcm1Mesh {


    static final String ROOT="models/formed/void_constrained_mining_field";
    static final String[] SOLID={"Housing","Rotor","Tail","Head"},FIELD={"Bench","CopperLode","MixedLode","Cut","Slats","CopperLoad0","MixedLoad0","CopperLoad1","MixedLoad1","CopperLoad2","MixedLoad2","CopperLoad3","MixedLoad3","CopperLoad4","MixedLoad4","CopperLoad5","MixedLoad5"},METALS={"Steel","Nickel","Pearl","Slate","Oxide","Invar","Graphite","Seal","Brass","Copper","Enamel","Gun"};
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    record Bank(int group,int mask,int[] channels,int[][] ranges){}
    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Bank> banks=new ArrayList<>();final ShmMesh field;
    final Bank[] selected=new Bank[17];final Matrix4f[][] pose=new Matrix4f[1][4];final float[][] colors=new float[33][4],weights=new float[17][31];
    final float[][][] tracks=new float[17][661][];final boolean[] visible=new boolean[17];final boolean[][] modes=new boolean[2][17];final float[][] pivot=new float[3][3];final int[] channels=new int[17];
    static void require(boolean b,String m)throws IOException{if(!b)throw new IOException("VCM-1 "+m);}
    static InputStream open(MachineUpload<?> in,String name)throws IOException{return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(name));}
    Vcm1Mesh(MachineUpload<?> in)throws IOException{
    JsonObject d;try(var r=new InputStreamReader(open(in,ROOT+".timeline.json"),StandardCharsets.UTF_8)){d=MeshTimeline.withoutRigidTracks(r);}
    require(d.get("gridSha256").getAsString().equals("c3f40394faba9f21492e83b9de845ea0ca0ca0bea178366098330ccc515cc3ad")&&d.get("fps").getAsInt()==30,"asset revision");
    var ids=new HashMap<String,Integer>();var ms=d.getAsJsonArray("materialIndex");for(int i=0;i<ms.size();i++)ids.put(ms.get(i).getAsString(),i);
    for(var e:d.getAsJsonObject("emissive").entrySet()){int i=ids.get(e.getKey());var v=e.getValue().getAsJsonArray();for(int j=0;j<3;j++)colors[i][j]=v.get(0).getAsJsonArray().get(j).getAsFloat();colors[i][3]=v.get(1).getAsFloat();}
    var fieldTracks=d.getAsJsonObject("field").getAsJsonObject("tracks");for(int g=0;g<17;g++){var track=fieldTracks.getAsJsonObject(FIELD[g]);channels[g]=track.getAsJsonArray("channels").size();var keys=track.getAsJsonArray("keys");require(keys.size()==661&&channels[g]<=31,"curve");
    for(int f=0;f<661;f++){var r=keys.get(f).getAsJsonArray();var v=tracks[g][f]=new float[channels[g]];for(int j=0;j<v.length;j++)v[j]=r.get(j).getAsFloat();}}
    for(int k=0;k<2;k++)for(var val:d.getAsJsonObject("modes").getAsJsonArray(k==0?"precise":"random"))modes[k][List.of(FIELD).indexOf(val.getAsString())]=true;
    try(var s=PackedShm.openForUpload(open(in,ROOT+".bin.gz"))){
    require(s.readInt()==0x53484d31&&s.readUnsignedShort()==4&&s.readUnsignedShort()==1&&s.readUnsignedShort()==3,"SHM header");
    for(int g=0;g<4;g++){pose[0][g]=new Matrix4f();var m=ShmMesh.read(s,in);int end=0;for(var el:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){var a=el.getAsJsonArray();int start=a.get(1).getAsInt(),n=a.get(2).getAsInt();require(start==end&&n>0&&n%3==0,"solid range");end+=n;solids.add(new Solid(m,g,ids.get(a.get(0).getAsString()),start,n));}require(end==m.indexCount(),"solid indices");}
    for(int g=0;g<3;g++){require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"rig");int n=s.readUnsignedShort();require(n==1||n==661,"pivot samples");for(int j=0;j<3;j++)pivot[g][j]=s.readFloat();s.skipNBytes((n-1L)*12);require(s.readUnsignedShort()==661,"angle track");s.skipNBytes(661L*16);require(s.readUnsignedShort()==1,"scale");s.skipNBytes(12);}require(s.read()==-1,"trailing rig");}
    try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,"models/formed/vcm1.banks.gz"))))){
    require(s.readInt()==0x56434d31,"field schema");int nv=s.readInt(),ni=s.readInt(),nb=s.readInt();require(nv==15796&&ni==21390&&nb==50,"field census");for(int i=0;i<nb;i++){int g=s.readUnsignedByte(),n=s.readUnsignedByte(),mask=0;int[] c=new int[n];for(int j=0;j<n;j++){c[j]=s.readUnsignedByte();mask|=1<<c[j];}
    int[][] ranges=new int[s.readUnsignedByte()][3];for(var r:ranges){r[0]=s.readUnsignedByte();r[1]=s.readInt();r[2]=s.readInt();require(r[0]<33&&r[1]>=0&&r[2]>0&&r[1]+r[2]<=ni,"index span");}banks.add(new Bank(g,mask,c,ranges));}
    field=ShmMesh.aep(nv,ni,in);var b=field.riftBytes();var tmp=new byte[8192];while(b.hasRemaining()){in.check();int z=Math.min(b.remaining(),tmp.length);s.readFully(tmp,0,z);b.put(tmp,0,z);}b.flip();require(s.read()==-1,"trailing field");}
    }
    void sample(Matrix4f mv,com.gtl.enhancedcore.common.vcm.Vcm1Clock c,long tick,float partial,boolean fx){
    pose[0][0].set(mv);for(int g=0;g<3;g++)pose[0][g+1].set(mv).translate(pivot[g][0],pivot[g][1],pivot[g][2]).rotateZ((float)c.angle(g,tick,partial));
    for(int g=0;g<17;g++){visible[g]=fx&&modes[c.mode()][g];if(!visible[g])continue;
    float f=c.fieldFrame(g,tick,partial);int sample=g>=5?5:g;
    if(g>=5&&f<40){visible[g]=false;continue;}float[] w=weights[g];int a=(int)f,b=Math.min(a+1,660);int mask=0;
    for(int j=0;j<channels[g];j++){float v=tracks[sample][a][j]*(1-(f-a))+tracks[sample][b][j]*(f-a);if(g==3){float q=c.cutGate(tick,partial);v=j==0?1-q:v*q;}w[j]=v;if(Math.abs(v)>1e-8)mask|=1<<j;}
    Bank prev=selected[g];if(prev!=null&&(mask&~prev.mask)==0)continue;selected[g]=null;for(var q:banks)if(q.group==g&&(mask&~q.mask)==0){selected[g]=q;break;}
    }}
}
