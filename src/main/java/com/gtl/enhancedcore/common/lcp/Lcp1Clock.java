package com.gtl.enhancedcore.common.lcp;
/** Synced, server-owned animation clock. Frame is from the authored 40fps cycle (80 game ticks).
 * A paid edge drives it; recipe handoffs have an eight-tick edge tolerance in the site.
 * Twelve ticks fade and brake, then a bounded zero-speed home settle returns an arbitrary final pose. */
public record Lcp1Clock(byte state,byte mode,long tick,float source,float alpha,float velocity){
    public static final byte IDLE=0,RUN=1,DRAIN=2;
    public static Lcp1Clock idle(long now){return new Lcp1Clock(IDLE,(byte)-1,now,0,0,0);}
    public boolean drive(){return state==RUN;}
    private float age(long t,float p){return Math.max(0,(float)Math.min(1e9,(double)(t-tick)+p));}
    private static float wrap(double v){double f=v%160;if(f<0)f+=160;return(float)f;}
    private float coastEnd(){return wrap(source+velocity*6);}
    private float homeDistance(){float f=coastEnd();return f<=80?-f:160-f;}
    private float homeTicks(){return Math.max(1f,Math.abs(homeDistance())*.75f);}
    private float speed(long t,float p){
        if(state==IDLE)return 0;
        float a=age(t,p);
        if(state==RUN)return a>=10?2:velocity+(2-velocity)*a/10;
        if(a<=12)return velocity*(1-a/12);
        float d=Math.max(0,Math.min(1,(a-12)/homeTicks()));
        return homeDistance()*6*d*(1-d)/homeTicks();
    }
    public float frame(long t,float p){
        if(state==IDLE)return 0;
        float a=age(t,p);
        if(state==RUN){float n=Math.min(10,a);return wrap(source+velocity*n+(2-velocity)*n*n/20+Math.max(0,a-10)*2);}
        if(a<=12)return wrap(source+velocity*a-velocity*a*a/24);
        float d=Math.max(0,Math.min(1,(a-12)/homeTicks()));
        return d>=1?0:wrap(coastEnd()+homeDistance()*d*d*(3-2*d));
    }
    public float effect(long t,float p){
        if(state==IDLE||mode<1)return 0;
        float a=age(t,p);return state==RUN?Math.min(1,alpha+(1-alpha)*a/10):Math.max(0,alpha*(1-a/12));
    }
    public float angle(int g,long t,float p){return (g==0?-1f:1f)*frame(t,p)*(float)(Math.PI/80);}
    public Lcp1Clock set(boolean on,byte m,long t){
        if(on && state==RUN && mode==m)return this;
        if(!on){if(state==IDLE)return this;if(state==DRAIN)return age(t,0)>=12+homeTicks()?idle(t):this;
            return new Lcp1Clock(DRAIN,mode,t,frame(t,0),effect(t,0),speed(t,0));}
        if(m!=1)m=-1;
        return new Lcp1Clock(RUN,m,t,frame(t,0),effect(t,0),speed(t,0));
    }
}
