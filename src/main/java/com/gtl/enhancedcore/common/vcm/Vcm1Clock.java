package com.gtl.enhancedcore.common.vcm;
import net.minecraft.network.FriendlyByteBuf;
/** All dynamics live on the visual side. Time unit for speeds and drains: authoring frames (30/s). */
public record Vcm1Clock(byte state,byte mode,long tick,float startPhase,float priorRun,float speed){
 public static final byte IDLE=0,RUN=1,DRAIN=2;
 public static Vcm1Clock idle(long t){return new Vcm1Clock(IDLE,(byte)0,t,-20,0,0);}
 static float mod(float x,float n){return x-(float)Math.floor(x/n)*n;}
 public float age(long t,float p){return (float)Math.max(0.,Math.min(8388608.,(t-tick+p)*1.5));}
 public float frame(long t,float p){float a=age(t,p);return state==RUN?(a<=440?a:200+mod(a-200,240)):state==DRAIN?440+Math.min(220,a):0;}
 public float phase(long t,float p){double a=age(t,p),v=Math.min(a,40),s=state==RUN?v*v/80.+Math.max(a-40,0):0;
  if(state==DRAIN){double d=drainHold(),u=Math.min(Math.max(a-d,0),40);s=speed*(Math.min(a,d)+u-u*u/80.);}
  return mod((float)(startPhase+s),240);}
 public double angle(int g,long t,float p){return (g==0?1:-12)*phase(t,p)*Math.PI/120.;}
 private float drainHold(){return priorRun<40?0:160;}
 public float fieldFrame(int g,long t,float p){float a=age(t,p);
  if(g==4)return 40+phase(t,p); // Slats: steady phase is rev(F)*240=F-40.
  if(g==3)return 40+phase(t,p);
  if(g<=2)return frame(t,p);
  int lot=(g-5)/2;float born=40+lot*40;
  // Freeze batch admission on the stop edge: only an already-moving batch may complete its old path.
  double elapsed=state==DRAIN?priorRun:state==RUN?a:0;
  if(elapsed<born)return 0;float local=mod((float)(elapsed-born),240);
  if(state==DRAIN)local+=a;
  return local>=178?0:40+local; // all six groups use precisely the same copper/mixed trajectory, shifted in time
 }
 public float cutGate(long t,float p){if(state==IDLE)return 0; float r=state==RUN?age(t,p):priorRun,x=Math.max(0,Math.min(1,(r-3)/35)),gate=x*x*(3-2*x);
  if(state==DRAIN){float y=Math.max(0,Math.min(1,(age(t,p)-7)/46));gate*=1-y*y*(3-2*y);}return gate;}
 public Vcm1Clock set(boolean on,byte m,long t){if(m!=0&&m!=1)m=mode;float a=age(t,0);
  if(state==IDLE)return on?new Vcm1Clock(RUN,m,t,startPhase,0,0):mode!=m?new Vcm1Clock(IDLE,m,t,startPhase,0,0):this;
  if(state==RUN){if(on&&m==mode)return this;return new Vcm1Clock(DRAIN,mode,t,phase(t,0),Math.min(a,440+(a>440?mod(a-440,240):0)),Math.min(1,a/40));}
  if(a<drainHold()+40)return this;float p=phase(t,0);return new Vcm1Clock(on?RUN:IDLE,m,t,p,0,0);}
 void writeOffsets(FriendlyByteBuf b){b.writeFloat(startPhase);b.writeFloat(priorRun);b.writeFloat(speed);}
 static Vcm1Clock read(FriendlyByteBuf b){return new Vcm1Clock(b.readByte(),b.readByte(),b.readVarLong(),b.readFloat(),b.readFloat(),b.readFloat());}
}
