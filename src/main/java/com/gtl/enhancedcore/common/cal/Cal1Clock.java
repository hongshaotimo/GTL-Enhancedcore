package com.gtl.enhancedcore.common.cal;
/** Visual only. Advance at 20 fps across adjacent paid batches. Freeze the board sequence
 * at loss of power; raise the heads before clearing the workpieces against safe stop F540. */
public record Cal1Clock(byte state,byte mode,long tick,float source,float offset){
 public static final byte IDLE=0,RUN=1,DRAIN=2;
 public static Cal1Clock idle(long t){return new Cal1Clock(IDLE,(byte)0,t,0,0);}
 public boolean drive(){return state==RUN;}
 public float age(long t,float p){return (float)Math.max(0,Math.min(1e9,(double)t-tick+p));}
 public float frame(long t,float p){double a=Math.max(0,(double)t-tick+p);if(state==IDLE)return 0;if(state==DRAIN)return 520+(float)Math.min(40,a);double f=20+a;return (float)(f<520?f:40+(f-40)%480);}
 public float blend(long t,float p){return state==DRAIN?Math.min(1,age(t,p)/20):state==RUN?Math.min(1,age(t,p)/20):1;}
 public Cal1Clock set(boolean on,byte m,long t){if(on&&state!=RUN)return new Cal1Clock(RUN,m,t,frame(t,0),0);if(state==RUN&&!on)return new Cal1Clock(DRAIN,m,t,frame(t,0),0);if(state==DRAIN&&age(t,0)>=40)return idle(t);return this;}
}
