package com.gtl.enhancedcore.common.mga;
/** Server-owned 8-second authored clips. Cross-recipe jobs never stack visual workpieces. */
public record Mga1Clock(byte state,byte mode,long tick,float source,float offset){
 public static final byte IDLE=0,RUN=1,DRAIN=2,HOLD=3;
 public static Mga1Clock idle(long n){return new Mga1Clock(IDLE,(byte)0,n,0,0);}
 public float phase(long n,float p){double v=source+(state==HOLD?0:Math.max(0,(double)n-tick+p)*1.2);
  return (float)(state==RUN?v%192:Math.min(192,v));}
 public float frame(long n,float p){return state==IDLE?0:mode*192+phase(n,p);}
 public boolean drive(){return state==RUN;}
 public Mga1Clock set(boolean on,boolean waiting,byte target,long now){
  if(state==IDLE)return on?new Mga1Clock(RUN,target,now,0,0):this;
  float ph=phase(now,0);
  if(on&&mode!=target)return new Mga1Clock(RUN,target,now,0,0);
  if(state==DRAIN&&ph>=192)return on?new Mga1Clock(RUN,target,now,0,0):idle(now);
  if(on)return state==RUN?this:new Mga1Clock(RUN,target,now,ph,0);
  if(waiting&&state!=DRAIN)return state==HOLD?this:new Mga1Clock(HOLD,mode,now,ph,0);
  if(state==RUN||state==HOLD)return new Mga1Clock(DRAIN,mode,now,ph,0);
  return this;}
}