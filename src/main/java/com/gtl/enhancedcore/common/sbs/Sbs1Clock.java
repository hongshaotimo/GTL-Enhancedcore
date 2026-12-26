package com.gtl.enhancedcore.common.sbs;
import java.io.*;
import java.util.zip.GZIPInputStream;
/** Time and last actual pose captured on transitions. Author translations are used by particles-free geometry and collisions. */
public record Sbs1Clock(byte state,byte mode,long tick,float source,float a,float b,float c,float gate,float left,float right){
 public static final byte IDLE=0,RUN=1,DRAIN=2;
 private static final float[][] TRACK=load();
 static float[][] load(){var a=new float[6][961];try(var in=new DataInputStream(new GZIPInputStream(java.util.Objects.requireNonNull(Sbs1Clock.class.getResourceAsStream("/data/gtl_enhancedcore/collision/sbs1.travel.gz"))))){for(var joint:a)for(int i=0;i<961;i++)joint[i]=in.readFloat();if(in.read()!=-1)throw new IOException("trailing travel");return a;}catch(IOException ex){throw new UncheckedIOException(ex);}}
 public static Sbs1Clock idle(long t){return new Sbs1Clock(IDLE,(byte)0,t,0,0,0,0,0,0,0);}
 public float age(long t,float p){return (float)Math.max(0.,Math.min(1e9,(double)t-tick+p));}
 public float frame(long t,float p){return state==RUN?(mode%3)*320+(float)(Math.max(0.,(double)t-tick+p)%320):state==DRAIN?source:0f;}
 private static float ease(float x){x=Math.max(0,Math.min(1,x));return x*x*(3f-2f*x);}
 public float disp(int g,long t,float p){float old=switch(g){case 0->a;case 1->b;case 2->c;case 3->gate;case 4->left;case 5->right;default->throw new IllegalArgumentException();};
 if(state==IDLE)return 0;
 float age=age(t,p);
 if(state==DRAIN)return old*(1-ease(age/(g==3?24:32f)));
 float f=frame(t,p);int k=(int)f;var tr=TRACK[g];
 // The float frame can round up to the final authored sample just before wrap.
 int next=Math.min(k+1,tr.length-1);
 return (mode>=3&&g>=3?0:tr[k]+(tr[next]-tr[k])*(f-k))+old*(1-ease(age/18f));}
 public boolean drive(){return state==RUN;}
 public Sbs1Clock set(boolean on,byte m,long t){
 if(!on&&state==DRAIN&&age(t,0)>=32)return idle(t);
 if(on && (state!=RUN || m!=mode) || !on&&state==RUN)return new Sbs1Clock(on?RUN:DRAIN,on?m:mode,t,on?0:frame(t,0),disp(0,t,0),disp(1,t,0),disp(2,t,0),disp(3,t,0),disp(4,t,0),disp(5,t,0));return this;}
}