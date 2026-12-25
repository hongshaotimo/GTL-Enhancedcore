
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.lgc.Lgc1Clock;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import com.mojang.blaze3d.platform.GlStateManager;

/** Both LODs share route state, transform and resources; only the nearby optical buffer is morphed. */
final class Lgc1Mesh {
 static final String ROOT="models/formed/large_gas_collector";
 static final String[] METALS={"Gun","Nickel","Steel","Enamel","Seal","Green","Copper","Carbon","Blue","Ochre","Brass","Blade","Ice","Tube"};
 static final String[] ORDER={"Gun","Nickel","Steel","Enamel","Seal","Green","Copper","Carbon","Blue","Ochre","Brass","Blade","Ice","Tube","Signal","White","Gold","Gas","Fluid","Mist"};
 static final String[] FIELD={"Inlet","Sample","Vent","Frost","Condensate","Droplets"};
 static final int[] CHANNELS={12,12,12,4,8,8};
 static final String TIMELINE="30d5932f89d93790da0d80bb30150cbbb0783f893a730e4bc8f7c6085734fa9d",SHM="27a9769cbb3aa6681ef264bab55b629f78ab429e2a49bf78a8a5f0f408e822d5",FAR="ee871ba30960b00a4443ff82ac7b9d9a8928021cba0e3d57cf0e65143e3b8d4f",FARMETA="444844ba035b7c4b5d28421e32daab7b1b029fc5daea7e44be6f3297147ace29",FIELDHASH="b7001cd28e161d3e78c8e076195ee162a33e1aebd0d20c677bfc145804f7132b";
 final float[][] colors=new float[20][4];
 record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
 record Field(int offset,int group,int material,float[] base,float[][] delta){}
 final ArrayList<Solid> near=new ArrayList<>(),far=new ArrayList<>();
 final ArrayList<Field> fields=new ArrayList<>();
 final List<float[][]> keys=new ArrayList<>();
 final Matrix4f[] pose={new Matrix4f(),new Matrix4f()};
 final ShmMesh optical;
 final ByteBuffer vertices,indices;final int[] triangles,triangleField;final float[] points;final long[] sorted;
 float effect;int count;private int vertexBuffer;private boolean dirty=true;
 private float lastFrame=-1;private byte lastMode=-2;
 static void req(boolean b,String m)throws IOException{if(!b)throw new IOException("LGC-1 "+m);}
 static byte[] read(MachineUpload<?> in,String suf,String sha,int cap)throws IOException{
  byte[] b;try(var f=((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suf))){b=f.readNBytes(cap+1);}
  try{req(b.length<=cap&&HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)).equals(sha),"hash "+suf);}catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}in.check();return b;
 }
 static int at(JsonArray a,int size,ByteBuffer b)throws IOException{int i=a.get(0).getAsInt();req(i>=0&&i%4==0&&a.get(1).getAsInt()==size&&i<=b.limit()-size,"stream range");return i;}
 static float value(float x)throws IOException{req(Float.isFinite(x),"non-finite field");return x;}
 private void bodies(MachineUpload<?> in,JsonObject meta,byte[] raw,ArrayList<Solid> dst,int expected)throws IOException{
   try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(raw))))){
    req(s.readInt()==0x53484d31&&s.readUnsignedShort()==2&&s.readUnsignedShort()==1&&s.readUnsignedShort()==1,"header");
    int faces=0;
    for(int g=0;g<2;g++){
      var m=ShmMesh.read(s,in);String group=g==0?"Housing":"Axial";int end=0;
      for(var e:meta.getAsJsonObject("shmRanges").getAsJsonArray(group)){
        var o=e.getAsJsonArray();int mat=List.of(ORDER).indexOf(o.get(0).getAsString()),first=o.get(1).getAsInt(),n=o.get(2).getAsInt();
        req(mat>=0&&mat<17&&first==end&&n>0&&n%3==0&&n<=m.indexCount()-first,"body range");dst.add(new Solid(m,g,mat,first,n));end+=n;
      } req(end==m.indexCount(),"body coverage");faces+=end/3;
    }
    req(faces==expected&&s.readShort()==-1&&s.readShort()==1&&s.readByte()==0&&s.readByte()==0&&s.readUnsignedShort()==321,"track");
    for(int i=0;i<321;i++)req(Math.abs(s.readFloat())<.00001&&Math.abs(s.readFloat()-5.164)<.00001&&Math.abs(s.readFloat())<.00001,"pivot");
    req(s.readUnsignedShort()==321,"rotation count");
    for(int i=0;i<321;i++){float x=value(s.readFloat()),y=value(s.readFloat()),z=value(s.readFloat()),v=value(s.readFloat());req(Math.abs(x)+Math.abs(z)<.00001&&Math.abs(y*y+v*v-1)<.0001,"rotation");}
    req(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1&&s.read()==-1,"scale");
   }
 }
 Lgc1Mesh(MachineUpload<?> in)throws IOException{
   var d=JsonParser.parseString(new String(read(in,".timeline.json",TIMELINE,1<<20),StandardCharsets.UTF_8)).getAsJsonObject();
   var fmeta=JsonParser.parseString(new String(read(in,".far.json",FARMETA,1<<20),StandardCharsets.UTF_8)).getAsJsonObject();
   for(var m:List.of(d,fmeta)){req(m.get("version").getAsString().equals("LGC-1")&&m.get("machine").getAsString().equals("gtceu:large_gas_collector"),"asset identity");
    var o=m.getAsJsonObject("materials").getAsJsonArray("order");for(int i=0;i<20;i++)req(o.get(i).getAsString().equals(ORDER[i]),"palette");}
   var lit=d.getAsJsonObject("materials").getAsJsonObject("light");for(var e:lit.entrySet()){int j=List.of(ORDER).indexOf(e.getKey());var row=e.getValue().getAsJsonArray();for(int i=0;i<3;i++)colors[j][i]=row.get(0).getAsJsonArray().get(i).getAsFloat();colors[j][3]=row.get(1).getAsFloat();}
   bodies(in,d,read(in,".bin.gz",SHM,4<<20),near,49612);bodies(in,fmeta,read(in,".far.bin.gz",FAR,2<<20),far,9108);
   var data=d.getAsJsonObject("field");byte[] raw;
   try(var z=new GZIPInputStream(new ByteArrayInputStream(read(in,".field.gz",FIELDHASH,4<<20)))){raw=z.readNBytes(2083329);req(raw.length==2083328&&z.read()==-1,"field length");}
   var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
   for(int g=0;g<FIELD.length;g++){var t=data.getAsJsonObject("tracks").getAsJsonObject(FIELD[g]);var ks=t.getAsJsonArray("keys");req(ks.size()==321&&t.getAsJsonArray("channels").size()==CHANNELS[g],"field keys");float[][] k=new float[321][CHANNELS[g]];for(int j=0;j<321;j++)for(int c=0;c<CHANNELS[g];c++)k[j][c]=value(ks.get(j).getAsJsonArray().get(c).getAsFloat());keys.add(k);}
   ByteBuffer vb=ByteBuffer.allocate(28*20000).order(ByteOrder.LITTLE_ENDIAN);triangles=new int[27728*3];triangleField=new int[27728];int nv=0,nt=0;
   for(var e:data.getAsJsonArray("arrays")){
     var o=e.getAsJsonObject();int group=List.of(FIELD).indexOf(o.get("group").getAsString()),mat=List.of(ORDER).indexOf(o.get("material").getAsString());
     int n=o.get("vertices").getAsInt(),tr=o.get("triangles").getAsInt();req(group>=0&&mat>=17&&mat<20&&n>0&&nv+n<=20000&&tr>0&&nt+tr<=27728,"morph census");
     int pp=at(o.getAsJsonArray("position3"),n*12,b),uv=at(o.getAsJsonArray("uv2"),n*8,b),ix=at(o.getAsJsonArray("indices"),tr*12,b);float[] base=new float[n*3];float[][] delta=new float[CHANNELS[group]][n*3];
     for(int j=0;j<n*3;j++)base[j]=value(b.getFloat(pp+j*4));var morph=o.getAsJsonArray("morphs");req(morph.size()==delta.length,"morph count");for(int c=0;c<delta.length;c++){int of=at(morph.get(c).getAsJsonArray(),n*12,b);for(int j=0;j<n*3;j++)delta[c][j]=value(b.getFloat(of+j*4));}
     for(int j=0;j<n;j++){vb.putFloat(base[j*3]).putFloat(base[j*3+1]).putFloat(base[j*3+2]).putFloat(value(b.getFloat(uv+j*8))).putFloat(value(b.getFloat(uv+j*8+4)));vb.put((byte)255).put((byte)255).put((byte)255).put((byte)mat).put((byte)0).put((byte)127).put((byte)0).put((byte)0);}
     for(int j=0;j<tr;j++){triangleField[nt+j]=group;for(int k=0;k<3;k++){int v=b.getInt(ix+j*12+k*4);req(v>=0&&v<n,"field index");triangles[(nt+j)*3+k]=nv+v;}}
     fields.add(new Field(nv,group,mat,base,delta));nt+=tr;nv+=n;
   }req(nt==27728,"total optical faces");
   var bao=new ByteArrayOutputStream(vb.position()+triangles.length*4+32);try(var out=new DataOutputStream(bao)){out.writeInt(nv);out.writeInt(nt*3);for(float k:new float[]{-9,0,-7,9,12,7})out.writeFloat(k);out.write(vb.array(),0,vb.position());for(int x:triangles)out.writeInt(Integer.reverseBytes(x));}
   optical=ShmMesh.read(new DataInputStream(new ByteArrayInputStream(bao.toByteArray())),in);vertices=ByteBuffer.allocateDirect(vb.position()).order(ByteOrder.LITTLE_ENDIAN);vertices.put(vb.array(),0,vb.position()).flip();indices=ByteBuffer.allocateDirect(triangles.length*4).order(ByteOrder.nativeOrder());points=new float[nv*3];sorted=new long[nt];
 }
 static boolean show(int group,byte mode){return mode>0&&(group<=1||group==2&&mode<=3||group>=3&&mode>=4);}
 void sample(Matrix4f mv,Lgc1Clock c,long tick,float part,boolean fx,boolean lod){
   pose[0].set(mv);pose[1].set(mv).translate(0,5.164f,0).rotateY(c.angle(0,tick,part));
   effect=fx&&!lod?c.effect(tick,part):0;if(effect<=0)return;
   float f=c.fieldFrame(tick,part);int a=(int)f,b=Math.min(320,a+1);float u=f-a;
   if(f!=lastFrame||c.mode()!=lastMode){lastFrame=f;lastMode=c.mode();dirty=true;
     for(var field:fields){if(!show(field.group,c.mode()))continue;int start=field.offset*3,n=field.base.length;System.arraycopy(field.base,0,points,start,n);float[][] k=keys.get(field.group);
      for(int j=0;j<field.delta.length;j++){float v=k[a][j]+(k[b][j]-k[a][j])*u;if(v!=0)for(int i=0;i<n;i++)points[start+i]+=field.delta[j][i]*v;}
      for(int j=0;j<n/3;j++)for(int k0=0;k0<3;k0++)vertices.putFloat((field.offset+j)*28+k0*4,points[start+j*3+k0]);}
   }
 }
 void uploadSorted(byte mode){
  count=0;if(effect<=0)return;GlStateManager._glBindVertexArray(optical.vao());
  if(dirty){if(vertexBuffer==0)vertexBuffer=GL20.glGetVertexAttribi(0,GL15.GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING);GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER,vertexBuffer);vertices.position(0);GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER,0L,vertices);dirty=false;}
  int n=0;var m=pose[0];indices.clear();
  for(int t=0;t<triangleField.length;t++){if(!show(triangleField[t],mode))continue;int j=t*3,x=triangles[j]*3,y=triangles[j+1]*3,z=triangles[j+2]*3;
   float px=points[x]+points[y]+points[z],py=points[x+1]+points[y+1]+points[z+1],pz=points[x+2]+points[y+2]+points[z+2];float eye=px*m.m02()+py*m.m12()+pz*m.m22();int raw=Float.floatToRawIntBits(eye),ordered=raw^((raw>>31)&0x7fffffff);sorted[n++]=((long)ordered<<32)|(t&0xffffffffL);}
  Arrays.sort(sorted,0,n);for(int i=0;i<n;i++){int j=(int)sorted[i]*3;indices.putInt(triangles[j]).putInt(triangles[j+1]).putInt(triangles[j+2]);}count=n*3;indices.flip();GL15.glBufferSubData(GL15.GL_ELEMENT_ARRAY_BUFFER,0L,indices);
 }
}
