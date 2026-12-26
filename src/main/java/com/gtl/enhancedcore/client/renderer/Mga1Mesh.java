package com.gtl.enhancedcore.client.renderer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.mga.Mga1Clock;
import java.io.*;import java.util.zip.GZIPInputStream;
import org.joml.*;
/** Native SHM1 fixed and rigid animated groups. Uses the same controller-relative frame on each pass. */
final class Mga1Mesh {
 static final byte[] TYPE={0,0,0,0,0,0,0,0,0,0,0,0,1,1,1,1,1,1,1,1,1,0,2,2,2,2,2,2,2,2,2,2,2,2,0,2,2,2,2,2,2,2,2,2,2,2,2,0,2,2,2,2,2,2,2,2,2,2,2,2,2,2,2,2,2,2,2};
 final ShmMesh[] body=new ShmMesh[67];final float[][][][] keys=new float[67][3][][];
 final Matrix4f[] pose=new Matrix4f[67]; final boolean[] visible=new boolean[67];
 final Quaternionf rotation=new Quaternionf(),target=new Quaternionf();
 static void check(boolean b)throws IOException{if(!b)throw new IOException("MGA-1 invalid SHM1 assembly");}
 Mga1Mesh(MachineUpload<?> u)throws IOException{
  var rp=(net.minecraft.server.packs.resources.ResourceProvider)u;try(var d=new DataInputStream(new BufferedInputStream(new GZIPInputStream(rp.open(GTLEnhancedcore.id("models/formed/mage_assembler.bin.gz")))))){
   check(d.readInt()==0x53484d31&&d.readUnsignedShort()==67&&d.readUnsignedShort()==1&&d.readUnsignedShort()==66);
   int counts=0;for(int i=0;i<67;i++){u.check();body[i]=ShmMesh.read(d,u);pose[i]=new Matrix4f();counts+=body[i].indexCount();}check(counts==176028*3);
   for(int i=1;i<67;i++){check(d.readShort()==-1&&d.readShort()==i&&d.readByte()==(TYPE[i]==0?0:1)&&d.readByte()==0);
    for(int k=0;k<3;k++){int n=d.readUnsignedShort(),w=k==1?4:3;check(n==1||n==577);var t=keys[i][k]=new float[n][w];for(var a:t)for(int j=0;j<w;j++){a[j]=d.readFloat();check(Float.isFinite(a[j]));}}}
   check(d.read()==-1);
  }}
 static float v(float[][] keys,int a,int b,int k,float u){if(keys.length==1)return keys[0][k];return keys[a][k]+(keys[b][k]-keys[a][k])*u;}
 void sample(Matrix4f base,Mga1Clock c,long n,float p,boolean fx){
  pose[0].set(base);visible[0]=true;float f=c.frame(n,p);int a=(int)f,b=java.lang.Math.min(576,a+1);float u=f-a;
  for(int i=1;i<67;i++){int ty=TYPE[i];if(ty!=0&&(c.state()==Mga1Clock.IDLE||(ty==2&&(!fx||c.state()==Mga1Clock.HOLD)))){visible[i]=false;continue;}
   var pos=keys[i][0];var q=keys[i][1];var sc=keys[i][2];float x=v(sc,a,b,0,u),y=v(sc,a,b,1,u),z=v(sc,a,b,2,u);if(x*y*z<1e-9f){visible[i]=false;continue;}visible[i]=true;
   var qa=q[q.length==1?0:a];var qb=q[q.length==1?0:b];rotation.set(qa[0],qa[1],qa[2],qa[3]);if(q.length>1)rotation.slerp(target.set(qb[0],qb[1],qb[2],qb[3]),u);
   pose[i].set(base).translate(v(pos,a,b,0,u),v(pos,a,b,1,u),v(pos,a,b,2,u)).rotate(rotation).scale(x,y,z);
  }}
}
