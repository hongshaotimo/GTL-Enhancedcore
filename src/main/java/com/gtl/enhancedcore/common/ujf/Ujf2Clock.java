package com.gtl.enhancedcore.common.ujf;
/** Server-anchored inertial presentation, never a recipe scheduler. Exact .6 frame/tick sustains 320 ticks/192 frames. */
public record Ujf2Clock(byte state,byte mode,long tick,float source,float offset){
 public static final byte IDLE=0,RUN=1,DRAIN=2;
 public Ujf2Clock{if(state<0||state>2||!Float.isFinite(source)||source<0||source>=192||!Float.isFinite(offset)||offset<0||offset>1)throw new IllegalArgumentException("invalid UJF presentation");}
 public static Ujf2Clock idle(long t){return new Ujf2Clock(IDLE,(byte)0,t,0,0);}
 private double dt(long t,float p){return Math.max(0,Math.min(1e12,(double)t-tick+p));}
 private double slope(){return state==RUN?.18:state==DRAIN?-.105:0;}
 private double target(){return state==RUN?1:0;}
 private double ramp(double dt){return state==IDLE?0:Math.min(dt,Math.abs(target()-offset)/Math.abs(slope()));}
 public float speed(long t,float p){return state==IDLE?0:(float)Math.max(0,Math.min(1,offset+slope()*ramp(dt(t,p))));}
 public float frame(long t,float p){if(state==IDLE)return source;double d=dt(t,p),r=ramp(d);double next=offset+slope()*r;double f=(source+.6*((offset+next)*.5*r+next*(d-r)))%192;return Math.min(Math.nextDown(192f),(float)f);}
 public Ujf2Clock set(boolean on,byte mode,long now){
  if(on&&state==RUN||!on&&state==IDLE)return this;
  float f=frame(now,0),s=speed(now,0);
  if(on)return new Ujf2Clock(RUN,mode,now,f,s);
  if(state==RUN)return new Ujf2Clock(DRAIN,mode,now,f,s);
  return s<=1e-6?new Ujf2Clock(IDLE,mode,now,f,0):this;
 }
}