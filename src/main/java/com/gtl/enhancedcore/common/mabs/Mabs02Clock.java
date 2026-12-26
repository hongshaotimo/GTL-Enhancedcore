package com.gtl.enhancedcore.common.mabs;
import java.io.*;
import java.util.zip.GZIPInputStream;
/** Time and last actual pose captured on transitions. Author translations are used by particles-free geometry and collisions. */
public record Mabs02Clock(byte state,byte mode,long tick,float source,float a,float b,float c){
 public static final byte IDLE=0,RUN=1,DRAIN=2;
 private static final float[][] TRACK=load();
 static float[][] load(){var a=new float[3][641];try(var in=new DataInputStream(new GZIPInputStream(java.util.Objects.requireNonNull(Mabs02Clock.class.getResourceAsStream("/data/gtl_enhancedcore/collision/mabs02.travel.gz"))))){for(var joint:a)for(int i=0;i<641;i++)joint[i]=in.readFloat();if(in.read()!=-1)throw new IOException("trailing travel");return a;}catch(IOException ex){throw new UncheckedIOException(ex);}}
 public static Mabs02Clock idle(long t){return new Mabs02Clock(IDLE,(byte)0,t,0,0,0,0);}
 public float age(long t,float p){return (float)Math.max(0.,Math.min(1e9,(double)t-tick+p));}
 public float frame(long t,float p){return state==RUN?(mode%2)*320+(float)(Math.max(0.,(double)t-tick+p)%320):state==DRAIN?source:0f;}
 private static float ease(float x){x=Math.max(0,Math.min(1,x));return x*x*(3f-2f*x);}
 public float disp(int g,long t,float p){float old=switch(g){case 0->a;case 1->b;case 2->c;default->throw new IllegalArgumentException();};
 if(state==IDLE)return 0;
 float age=age(t,p);
 if(state==DRAIN)return old*(1-ease(age/(32f)));
 float f=frame(t,p);int k=(int)f;var tr=TRACK[g];
 // The float frame can round up to the final authored sample just before wrap.
 int next=Math.min(k+1,tr.length-1);
 return (tr[k]+(tr[next]-tr[k])*(f-k))+old*(1-ease(age/18f));}
 public boolean drive(){return state==RUN;}
 public Mabs02Clock set(boolean on,byte m,long t){
 if(!on&&state==DRAIN&&age(t,0)>=32)return idle(t);
 if(on && (state!=RUN || m!=mode) || !on&&state==RUN)return new Mabs02Clock(on?RUN:DRAIN,on?m:mode,t,on?0:frame(t,0),disp(0,t,0),disp(1,t,0),disp(2,t,0));return this;}
}