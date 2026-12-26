package com.gtl.enhancedcore.common.mwm;
/** One turn per 160 paid-drive ticks at speed. Keep physical direction/phase on every interrupted edge. */
public record Mwm1Clock(boolean drive,float startPhase,long tick,float v0,float level0,float pilot10,float pilot20) {
    public static Mwm1Clock idle(long t){return new Mwm1Clock(false,0,t,0,0,0,0);}
    double age(long t,float p){return Math.max(0,((double)t-tick)+p);}
    public float frame(long t,float p){double dt=age(t,p);return (float)(drive?(dt<100?20+dt:120+(dt-100)%160):(v0>0||level0>0?Math.min(400,280+dt):0));}
    public float velocity(long t,float p){double dt=age(t,p);return (float)(drive?v0+(1-v0)*Math.min(1,dt/40):v0*(1-Math.min(1,Math.max(0,dt-40)/40)));}
    public float angle(long t,float p){double dt=age(t,p),u=Math.min(40,dt),w=Math.min(40,Math.max(0,dt-40));
        double distance=drive?u*v0+(1-v0)*u*u/80+Math.max(0,dt-40):v0*(u+w-w*w/80);return (float)((startPhase+distance*(Math.PI/80))%(2*Math.PI));}
    public float from(int g){return g==0?level0:g==1?pilot10:pilot20;}
    public static double ease(double v){v=Math.max(0,Math.min(1,v));return v*v*(3-2*v);}
    public float gain(int group,long t,float p){double dt=age(t,p),base=from(group);int st=group==2?9:0,len=group==0?40:14;
       return (float)(drive?base+(1-base)*ease((dt-st)/len):base*(1-ease((dt-(group==0?40:group==1?59:64))/(group==0?40:16))));}
    public Mwm1Clock set(boolean wanted,long t){return drive==wanted?this:new Mwm1Clock(wanted,angle(t,0),t,velocity(t,0),gain(0,t,0),gain(1,t,0),gain(2,t,0));}
}