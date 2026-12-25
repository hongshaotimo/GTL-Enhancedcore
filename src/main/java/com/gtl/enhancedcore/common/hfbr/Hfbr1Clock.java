package com.gtl.enhancedcore.common.hfbr;
import java.io.*;import java.util.zip.GZIPInputStream;import net.minecraft.network.FriendlyByteBuf;
/** 20 fps authored curves. The 35 offsets exist only on transition edges; paid lots share one playhead. */
public record Hfbr1Clock(byte state,byte mode,long tick,float[] offsets){
 public static final byte IDLE=0,RUN=1,DRAIN=2;
 private static final float[][] TRACK=load(); private static final float[] ZERO=new float[35];
 private static float[][] load(){float[][] v=new float[35][561];try(var s=new DataInputStream(new GZIPInputStream(java.util.Objects.requireNonNull(Hfbr1Clock.class.getResourceAsStream("/data/gtl_enhancedcore/collision/hfbr1.clock.gz"))))){for(float[] a:v)for(int i=0;i<561;i++)a[i]=s.readFloat();if(s.read()!=-1)throw new IOException("HFBR track length");}catch(IOException e){throw new UncheckedIOException(e);}return v;}
 public static Hfbr1Clock idle(long t){return new Hfbr1Clock(IDLE,(byte)0,t,ZERO);}
 public boolean drive(){return state==RUN;}
 public float age(long t,float p){return (float)Math.max(0.,Math.min(1e9,(double)t-tick+p));}
 public float frame(long t,float p){double a=Math.max(0.,(double)t-tick+p);if(state==IDLE)return 0;if(state==DRAIN)return 520+(float)Math.min(20,a);double f=20+a;return(float)(f<520?f:40+(f-40)%480);}
 public float value(int k,long t,float p){float f=frame(t,p);int i=(int)f;float v=TRACK[k][i]+(TRACK[k][Math.min(i+1,560)]-TRACK[k][i])*(f-i);
  if(offsets==ZERO)return v;float u=Math.min(1,age(t,p)/20f);float start=TRACK[k][state==RUN?20:520]+offsets[k];return v+(start-v)*(1-u*u*(3-2*u));}
 public Hfbr1Clock set(boolean on,byte m,long t){byte next=on?RUN:state==RUN?DRAIN:state;if(next!=state){float[] a=new float[35];for(int i=0;i<35;i++)a[i]=value(i,t,0)-TRACK[i][on?20:520];boolean blend=false;for(float x:a)blend|=Math.abs(x)>1e-6f;return new Hfbr1Clock(next,(byte)0,t,blend?a:ZERO);}if(state==DRAIN&&age(t,0)>=20)return idle(t);return this;}
 public void writeOffsets(FriendlyByteBuf b){boolean any=false;for(float v:offsets)any|=v!=0;b.writeBoolean(any);if(any)for(float v:offsets)b.writeFloat(v);}
 public static Hfbr1Clock read(FriendlyByteBuf b){byte s=b.readByte(),m=b.readByte();long t=b.readVarLong();float[] v=ZERO;if(b.readBoolean()){v=new float[35];for(int i=0;i<35;i++)v[i]=b.readFloat();}return new Hfbr1Clock(s,m,t,v);}
}