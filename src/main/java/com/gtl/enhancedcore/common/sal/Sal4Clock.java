package com.gtl.enhancedcore.common.sal;
import java.util.Arrays;
import net.minecraft.network.FriendlyByteBuf;

/** Visual-only edge clock. Only already-issued lots drain; the eight display slots never stand for inventory. */
public final class Sal4Clock {
    static final long NONE=Long.MIN_VALUE;
    public final boolean drive;public final long epoch,edge,brake;public final float startFrame,runBias,brakePhase,brakeFrame;
    private final long[] births;
    private Sal4Clock(boolean d,long e,long t,long b,float f,float rh,float ph,float bf,long[] a){drive=d;epoch=e;edge=t;brake=b;startFrame=f;runBias=rh;brakePhase=ph;brakeFrame=bf;births=a;}
    public static Sal4Clock idle(){long[] a=new long[8];Arrays.fill(a,NONE);return new Sal4Clock(false,0,0,0,20,0,0,1060,a);}
    static float wrap(double f){return f<700?(float)f:(float)(380+(f-380)%320);}
    private static float steadyAngle(float f){float u=Math.max(0,Math.min(1,(f-20)/40)),v=Math.max(0,Math.min(1,(f-1020)/40));return 9f*(20*u*u+Math.max(0,Math.min(960,f-60))+40*v-20*v*v);}
    public float frame(double t){if(drive||t<brake)return wrap(startFrame+Math.max(0,t-epoch));return (float)Math.min(1080,brakeFrame+Math.max(0,t-brake));}
    public float bias(double t){if(drive||t<brake)return runBias;float u=(float)Math.max(0,Math.min(1,(t-brake)/Math.max(1,1060-brakeFrame)));return brakePhase*(1-u*u*(3-2*u));}
    private long birth(int slot,double t){
      long b=births[slot];if(!drive)return b;
      long first=epoch+Math.round(60-startFrame),elapsed=(long)Math.floor(t-first);
      if(elapsed<0)return b;long n=elapsed/40,last=n-Math.floorMod(n+slot,8);if(last<0)return b;
      long candidate=first+last*40;if(candidate<edge)return b;
      return Math.max(b,candidate);
    }
    public float age(int i,double t){long b=birth(i,t);return b==NONE||t<b||t-b>=320?-1:(float)(t-b);}
    public boolean active(double t){for(int i=0;i<8;i++)if(age(i,t)>=0)return true;return false;}
    public Sal4Clock set(boolean d,long t){return set(d,t,true);}
    public Sal4Clock set(boolean d,long t,boolean drainLots){
      if(d==drive)return this;long[] a=new long[8];long until=t;
      for(int i=0;i<8;i++){long b=birth(i,d?t:Math.nextDown((double)t));a[i]=b!=NONE&&t-b<320?b:NONE;if(a[i]!=NONE&&drainLots)until=Math.max(until,b+360);}
      if(d){
        if(t<brake)return new Sal4Clock(true,epoch,t,0,startFrame,runBias,runBias,1020,a);
        float old=frame(t),speed=Math.max(0,Math.min(1,(1060-old)/40f)),f=20+40*speed;
        float shift=angleDifference(steadyAngle(old)+bias(t),steadyAngle(f));return new Sal4Clock(true,t,t,0,f,shift,shift,1020,a);
      }
      float w=wrap(startFrame+(until-epoch)),speed=Math.max(0,Math.min(1,(w-20)/40f)),f=1060-40*speed;
      return new Sal4Clock(false,epoch,t,until,startFrame,runBias,angleDifference(steadyAngle(w)+bias(t),steadyAngle(f)),f,a);
    }
    static float angleDifference(float a,float b){float v=(a-b)%360;return v>180?v-360:v<-180?v+360:v;}
    /** Absolute reference for this exact lot's age; all 15 weights sampled at the same frame and same depth. */
    public float lot(int i,double t){float a=age(i,t);if(a<0)return -1;float local=(a-40*i)%320;if(local<0)local+=320;return 380+local;}
    public float station(int j,double t){for(int i=0;i<8;i++){float a=age(i,t);if(a>=0&&Math.abs(a-40*(j+1))<=19.999f)return lot(i,t);}return 0;}
    public float inlet(double t){for(int i=0;i<8;i++){float a=age(i,t);if(a>=0&&a<20)return lot(i,t);}return drive?frame(t):0;}
    public float outlet(double t){for(int i=0;i<8;i++)if(age(i,t)>287)return lot(i,t);return 0;}
    public void write(FriendlyByteBuf b){b.writeBoolean(drive);b.writeLong(epoch);b.writeLong(edge);b.writeLong(brake);b.writeFloat(startFrame);b.writeFloat(runBias);b.writeFloat(brakePhase);b.writeFloat(brakeFrame);for(long v:births)b.writeLong(v);}
    public static Sal4Clock read(FriendlyByteBuf b){boolean d=b.readBoolean();long e=b.readLong(),t=b.readLong(),bb=b.readLong();float f=b.readFloat(),r=b.readFloat(),p=b.readFloat(),bf=b.readFloat();long[] a=new long[8];for(int i=0;i<8;i++)a[i]=b.readLong();return new Sal4Clock(d,e,t,bb,f,r,p,bf,a);}
}

