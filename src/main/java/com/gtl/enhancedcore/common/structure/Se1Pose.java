package com.gtl.enhancedcore.common.structure;
import java.io.*;import java.util.zip.GZIPInputStream;
public final class Se1Pose {
 private static final float[][] v=new float[3][6001];static{try(var i=new DataInputStream(new GZIPInputStream(Se1Pose.class.getResourceAsStream("/data/gtl_enhancedcore/collision/se1.pose.gz")))){for(var a:v)for(int k=0;k<a.length;k++)a[k]=i.readFloat();if(i.read()!=-1)throw new IOException();}catch(IOException e){throw new ExceptionInInitializerError(e);}}
 public static float get(int g,float f){int a=Math.max(0,Math.min((int)f,6000)),b=Math.min(6000,a+1);return v[g][a]+(v[g][b]-v[g][a])*(f-a);}
 public static float[] at(float f){return new float[]{get(0,f),get(1,f),get(2,f)};}
}