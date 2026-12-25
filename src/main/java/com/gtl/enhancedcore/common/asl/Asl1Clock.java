package com.gtl.enhancedcore.common.asl;
/** Server-driven 20fps timecode. The 88-tick steady interval relabels equivalent physical lots.
 * The author has two sixfold reels; add one 60 degree turn at each relabel. */
public record Asl1Clock(byte state,byte mode,long tick,float source,int cycles,float cutFrame){
    public static final byte IDLE=0,RUN=1,DRAIN=2,RESTART=3;
    public static Asl1Clock idle(long t){return new Asl1Clock(IDLE,(byte)-1,t,0,0,0);}
    public boolean drive(){return state==RUN||state==RESTART;}
    private double elapsed(long t,float p){return Math.max(0,Math.min(1e12,(double)(t-tick)+p));}
    private double raw(long t,float p){return source+elapsed(t,p);}
    public float frame(long t,float p){
        if(state==IDLE)return 0;
        double f=raw(t,p);if(state==DRAIN||state==RESTART)return (float)Math.min(788,f);
        return (float)(f<426?f:338+(f-338)%88);
    }
    public int loopCycles(long t,float p){
        if(state!=RUN)return Math.floorMod(cycles,6);
        double f=raw(t,p);
        return Math.floorMod(cycles+(int)((f<426?0:Math.floor((f-338)/88))%6),6);
    }
    public boolean allowsLot(int lot,long t,float p){
        return lot>=0&&lot<6&&mode>0&&(state==RUN||((state==DRAIN||state==RESTART)&&cutFrame>=6+88*lot));
    }
    public Asl1Clock set(boolean on,byte m,long t){
        if(m<=0)m=-1;
        if(!on){
            if(state==IDLE)return this;
            if(state==DRAIN||state==RESTART){
                if(frame(t,0)>=788)return new Asl1Clock(IDLE,(byte)-1,t,0,(cycles+9)%6,0);
                return state==DRAIN?this:new Asl1Clock(DRAIN,mode,tick,source,cycles,cutFrame);
            }
            float f=frame(t,0);int n=loopCycles(t,0);
            if(f<6)return new Asl1Clock(IDLE,(byte)-1,t,0,n,0);
            return new Asl1Clock(DRAIN,mode,t,f,n,f);
        }
        if(state==IDLE)return new Asl1Clock(RUN,m,t,0,cycles,0);
        if(state==DRAIN||state==RESTART){
            if(frame(t,0)>=788)return new Asl1Clock(RUN,m,t,0,(cycles+9)%6,0);
            return state==RESTART?this:new Asl1Clock(RESTART,mode,tick,source,cycles,cutFrame);
        }
        if(m==mode)return this;
        return new Asl1Clock(RUN,m,t,frame(t,0),loopCycles(t,0),0);
    }
}
