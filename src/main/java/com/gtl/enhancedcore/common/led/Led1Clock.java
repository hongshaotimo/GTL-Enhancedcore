package com.gtl.enhancedcore.common.led;
public record Led1Clock(byte state,byte mode,long tick,float source,float offset){
 public static final byte IDLE=0,RUN=1,DRAIN=2;
 public Led1Clock{if(state<0||state>2||!Float.isFinite(source)||source<0||source>=340||!Float.isFinite(offset)||offset<0||offset>1)throw new IllegalArgumentException("LED clock");}
 public static Led1Clock idle(long t){return new Led1Clock(IDLE,(byte)0,t,0,1);}
 public static Led1Clock preview(){return new Led1Clock(RUN,(byte)1,0,155,0);}
 private double elapsed(long t,float p){return Math.max(0,Math.min(1e12,(double)t-tick+p));}
 public float frame(long t,float p){return state==RUN?Math.min(Math.nextDown(340f),(float)((source+elapsed(t,p))%340)):source;}
 public float rest(long t,float p){return state==IDLE?1:state==DRAIN?Math.min(1f,offset+(float)elapsed(t,p)/40):Math.max(0,offset-(float)elapsed(t,p)/24);}
 public double stamp(long t,float p){return state*100000.0+frame(t,p)+rest(t,p)*8192;}
 public Led1Clock set(boolean on,byte mode,long now){
  if(on && state!=RUN)return new Led1Clock(RUN,mode,now,frame(now,0),state==IDLE?0:rest(now,0));
  if(!on && state==RUN)return new Led1Clock(DRAIN,mode,now,frame(now,0),rest(now,0));
  if(!on && state==DRAIN && rest(now,0)>=1)return idle(now);return this;
 }
}