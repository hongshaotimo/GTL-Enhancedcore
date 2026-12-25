package com.gtl.enhancedcore.common.icv;
import java.io.*;import java.util.zip.*;
public final class Icv1Motion{
 private static final float[][] X=new float[8][281];
 static{try(var d=new DataInputStream(new GZIPInputStream(Icv1Motion.class.getResourceAsStream("/data/gtl_enhancedcore/collision/icv1-motion.gz")))){for(var g:X)for(int i=0;i<281;i++)g[i]=d.readFloat();if(d.read()!=-1)throw new IOException();}catch(IOException e){throw new UncheckedIOException(e);}}
 private static float at(int g,float f){f=Math.max(0,Math.min(280,f));int i=(int)f;return X[g][i]+(f-i)*(X[g][Math.min(280,i+1)]-X[g][i]);}
 public static float shift(int g,float f,float from,float blend){float a=at(g,f);return from>=0&&blend<1?a+(at(g,from)-a)*(1-blend):a;}
}