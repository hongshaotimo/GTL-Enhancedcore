package com.gtl.enhancedcore.common.syf;
import java.io.*;
public final class Syf1Motion{
 public static final int N=23;private static final float[][] samples=new float[401][N];
 static{try(var in=new DataInputStream(Syf1Motion.class.getResourceAsStream("/data/gtl_enhancedcore/syf1/poses.bin"))){for(var row:samples)for(int i=0;i<N;i++)row[i]=in.readFloat();if(in.read()!=-1)throw new IOException("shape");}catch(IOException e){throw new ExceptionInInitializerError(e);}}
 public static float at(float f,int k){f=Math.max(0,Math.min(400,f));int i=(int)f;return samples[i][k]+(f-i)*(samples[Math.min(400,i+1)][k]-samples[i][k]);}
}