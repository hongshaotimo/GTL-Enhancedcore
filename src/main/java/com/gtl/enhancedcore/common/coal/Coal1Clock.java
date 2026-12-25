package com.gtl.enhancedcore.common.coal;
/** Actual paid intervals admit a new visual lot at a 160-tick beat. Six authored lot slots are
 * ring-buffered by identical geometry; long jobs never restart the conveyor at batch completion.
 * Draining freezes the next admission, completes only admitted lots, and returns every empty carrier. */
public record Coal1Clock(byte state,byte mode,long tick,float source,float offset){
 public static final byte IDLE=0,RUN=1,DRAIN=2;
 public static final int BEAT=160,SLOTS=6;
 public static Coal1Clock idle(long t){return new Coal1Clock(IDLE,(byte)0,t,0,0);}
 public boolean drive(){return state==RUN;}
 public double elapsed(long t,float p){return Math.max(0,Math.min(1e12,(double)t-tick+p));}
 public float age(long t,float p){return(float)elapsed(t,p);}
 private long cutoff(){return state==DRAIN?(long)source:Long.MAX_VALUE;}
 private boolean admitted(long b){return b>=0&&b<cutoff();}
 private static long beat(double a){return(long)(a/BEAT);}
 private static float phase(double a){return(float)(a%BEAT);}
 public float frame(long t,float p){if(state==IDLE)return 0;double a=elapsed(t,p);
  if(state==DRAIN&&a>=cutoff()*BEAT)return(float)Math.min(1640,980+a-cutoff()*BEAT);
  return(float)(a<640?20+a:660+(a-640)%BEAT);}
 public float mechanicalFrame(int group,long t,float partial){
  if(state==IDLE)return 0;double a=elapsed(t,partial);
  if(group<16){int station=(group-1)/3;if(!admitted(beat(a)-station))return 0;return 20+BEAT*station+phase(a);}
  if(state==DRAIN&&a>=(cutoff()+3)*BEAT)return(float)Math.min(1640,1460+a-(cutoff()+3)*BEAT);
  return a<BEAT?(float)(20+a):180+phase(a);
 }
 /** Return -1 if no such lot is admitted. Authoring slot index is fixed; actual lot identity is cyclic. */
 public float stockFrame(int slot,long t,float p){
  if(state==IDLE)return -1;double a=elapsed(t,p);long b=Math.min(beat(a),cutoff()-1);
  b-=Math.floorMod(b-slot,SLOTS);if(!admitted(b))return -1;double age=a-b*BEAT;
  if(age>=SLOTS*BEAT)return -1;return(float)Math.min(1640,20+slot*BEAT+age);
 }
 public Coal1Clock set(boolean on,byte mode,long now){
  if(state==IDLE)return on?new Coal1Clock(RUN,mode,now,0,0):this;
  double a=elapsed(now,0);
  if(state==RUN&&!on)return new Coal1Clock(DRAIN,mode,tick,beat(a)+1,0);
  if(state==DRAIN){
   if(on&&a<cutoff()*BEAT)return new Coal1Clock(RUN,mode,tick,0,0);
   if(a>=(cutoff()+4)*BEAT)return on?new Coal1Clock(RUN,mode,now,0,0):idle(now);
  }
  return this;
 }
}
