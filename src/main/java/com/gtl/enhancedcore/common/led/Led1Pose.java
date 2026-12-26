package com.gtl.enhancedcore.common.led;
import java.io.*;import java.util.zip.GZIPInputStream;import org.joml.*;
public final class Led1Pose{
 public static final String ROOT="models/formed/lucid_etchdreamer";public static final int[] PHYS={0,3,4,5,6,14,15,16,17,25,26,27,28,36,37,38,39,49,50,51,52,60,61,62,63,71,72,73,74,82,83,84,85,95,96,97,98,106,107,108,109,117,118,119,120,128,129,130,131,141,142,143,144,152,153,154,155,163,164,165,166,174,175,176,177};
 private record Keys(float[] t,float[] q,float[] s){}
 private static class Data{static final Keys[] keys=load();}
 private static float[] channel(DataInputStream d,int size)throws IOException{int n=d.readUnsignedShort();if(n!=1&&n!=341)throw new IOException("LED sample count");float[] a=new float[size*n];for(int i=0;i<a.length;i++){a[i]=d.readFloat();if(!Float.isFinite(a[i]))throw new IOException("LED nonfinite pose");}return a;}
 private static Keys[] load(){try(var r=Led1Pose.class.getResourceAsStream("/data/gtl_enhancedcore/collision/led1.pose.gz");var d=new DataInputStream(new BufferedInputStream(new GZIPInputStream(r)))){if(d.readInt()!=0x4c454431||d.readUnsignedShort()!=201)throw new IOException("LED pose");Keys[] a=new Keys[202];for(int g=1;g<202;g++)a[g]=new Keys(channel(d,3),channel(d,4),channel(d,3));if(d.read()!=-1)throw new IOException("LED pose trailing data");return a;}catch(IOException e){throw new UncheckedIOException(e);}}
 private static final ThreadLocal<Quaternionf[]> Q=ThreadLocal.withInitial(()->new Quaternionf[]{new Quaternionf(),new Quaternionf()});
 private static float sample(float[] a,int s,int i,int j,float u,int k,float rest){float v=a[(a.length==s?0:i*s)+k],w=a[(a.length==s?0:j*s)+k],x=v+(w-v)*u;return x+(a[k]-x)*rest;}
 private static Quaternionf set(Quaternionf q,float[] a,int f){int i=a.length==4?0:f*4;return q.set(a[i],a[i+1],a[i+2],a[i+3]);}
 public static Matrix4f sample(int group,float frame,float rest,Matrix4f out){if(group==0)return out.identity();Keys a=Data.keys[group];int i=(int)frame,j=java.lang.Math.min(340,i+1);float u=frame-i;var qq=Q.get();var q=set(qq[0],a.q,i).slerp(set(qq[1],a.q,j),u);if(rest>0)q.slerp(set(qq[1],a.q,0),rest);q.normalize();
 return out.translation(sample(a.t,3,i,j,u,0,rest),sample(a.t,3,i,j,u,1,rest),sample(a.t,3,i,j,u,2,rest)).rotate(q).scale(sample(a.s,3,i,j,u,0,rest),sample(a.s,3,i,j,u,1,rest),sample(a.s,3,i,j,u,2,rest));}
}