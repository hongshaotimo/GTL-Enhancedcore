package com.gtl.enhancedcore.common.aal;
/** Only a visual clock. The server sends native formation size and accepted work edges. */
public record Aal1Clock(byte state,byte mode,long tick,float source,float offset){
 public static final byte IDLE=0,RUN=1,DRAIN=2;
 public static Aal1Clock idle(long t){return idle(t,(byte)8);}public static Aal1Clock idle(long t,byte m){return new Aal1Clock(IDLE,m,t,0,0);}
 public int inputs(){return Math.max(8,Math.min(64,mode));}
 public float age(long t,float p){return (float)Math.max(0,Math.min(1e9,(double)t-tick+p));}
 public float frame(long t,float p){double x=Math.max(0,(double)t-tick+p);if(state==IDLE)return 0;if(state==DRAIN)return (float)Math.min(1248,source+x);x+=offset;return (float)(x<560?x:448+(x-448)%112);}
 public float blend(long t,float p){return 1;} public boolean drive(){return state==RUN;}
 public boolean showLane(int g){return state!=DRAIN||g*112<source;}
 public Aal1Clock set(boolean on,byte m,long t){if(m!=mode)return on?new Aal1Clock(RUN,m,t,0,0):idle(t,m);
 if(on&&state!=RUN)return new Aal1Clock(RUN,m,t,0,state==DRAIN&&age(t,0)<5?source+age(t,0):0);
 if(!on&&state==RUN)return new Aal1Clock(DRAIN,m,t,frame(t,0),0);
 if(state==DRAIN&&frame(t,0)>=1248)return idle(t,m);return this;}
}