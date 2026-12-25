package com.gtl.enhancedcore.common.lgc;
/** Analytic state keyed by server tick, never restarted at a batch boundary. */
public record Lgc1Clock(byte state,byte mode,long tick,float source,float alpha,float velocity){
 public static final byte IDLE=0,RUN=1,DRAIN=2,SWITCH=3;
 public static Lgc1Clock idle(long now){return new Lgc1Clock(IDLE,(byte)-1,now,0,0,0);}
 private float age(long t,float p){return Math.max(0,(float)Math.min(10000000,(double)(t-tick)+p));}
 private static float wrap(float f){return (f%96+96)%96;}
 private float speed(long t,float p){float a=age(t,p);return state==IDLE?0:state==SWITCH?Math.min(1,velocity+a/16):state==RUN?Math.min(1,velocity+a/16):Math.max(0,velocity-a/16);}
 public float frame(long t,float p){
  if(state==IDLE)return source; float a=age(t,p);
  if(state==DRAIN){float n=Math.min(a,velocity*16);return wrap(source+velocity*n-n*n/32);}
  float n=Math.min(a,16*(1-velocity));return wrap(source+velocity*n+n*n/32+(a-n));
 }
 public float angle(int group,long t,float p){return frame(t,p)*(float)(Math.PI/12);}
 public float effect(long t,float p){float a=age(t,p);return mode<1||state==IDLE?0:state==RUN?Math.min(1,alpha+a/16):Math.max(0,alpha-a/(state==SWITCH?8:32));}
 public float fieldFrame(long t,float p){if(state==DRAIN)return 259+Math.min(39,age(t,p));return 112+frame(t,p);}
 public Lgc1Clock set(boolean on,byte m,long now){
  if(m<1||m>6)m=-1;
  if(on){if(state==RUN&&mode==m)return this;if(state==SWITCH&&age(now,0)<8)return this;
   if(state==RUN&&mode!=m&&effect(now,0)>0)return new Lgc1Clock(SWITCH,mode,now,frame(now,0),effect(now,0),speed(now,0));
   return new Lgc1Clock(RUN,m,now,frame(now,0),0,speed(now,0));}
  if(state==IDLE)return this;
  if(state==DRAIN){return age(now,0)>=32?new Lgc1Clock(IDLE,(byte)-1,now,frame(now,0),0,0):this;}
  return new Lgc1Clock(DRAIN,mode,now,frame(now,0),effect(now,0),speed(now,0));
 }
}
