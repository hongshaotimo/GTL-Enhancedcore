package com.gtl.enhancedcore.common.structure;

/**
 * Server-confirmed paid advances drive a display only. Short handoffs keep the
 * same phase; overdue local/remote leases fade even when the controller unloads.
 */
public final class Spc21Clock {
    public static final long SPC21=730;
    public static final int INJECT=20, LOOP_START=40, LOOP_END=187, PERIOD=147, RENEW=12, RELEASE=20;
    private static final int Q=128;
    private static final long NONE=Long.MIN_VALUE;
    public record Frame(float authored,float mechanical,float optics,float poseWeight,boolean enabled) {}
    public static final Frame STILL=new Frame(0,0,0,0,false);
    private long started=NONE, paid=NONE, notified=NONE, edge=0, interrupted=NONE;
    private int code;
    private boolean running;

    public void reset() {
        started=paid=notified=interrupted=NONE;
        edge=0;code=0;running=false;
    }
    public void paid(long now) {
        // Recipe engines can advance many jobs in one server tick; never move phase twice.
        if(paid==now)return;
        if(paid!=NONE&&now<paid)reset();
        paid=now;interrupted=NONE;
    }
    public void interrupt(long now){if(interrupted==NONE)interrupted=now;}
    public long lastPaid(){return paid;}

    public void update(long now,boolean enabled) {
        boolean renewable=paid!=NONE&&now>=paid&&now-paid<RENEW;
        // Normal ADD/GT batch changes may briefly go idle. Explicit disable is immediate.
        boolean wanted=enabled&&renewable&&(interrupted==NONE||now-interrupted<2);
        if(!wanted) {
            if(running) {
                code=code(advance(code/(double)Q,Math.clamp(now-edge,0,RENEW)));
                edge=now;running=false;
            }
            return;
        }
        if(!running) {
            started=paid;edge=paid;code=code(INJECT);running=true;notified=paid;
        }else if(paid-notified>=4) {
            double f=advance(INJECT,paid-started);
            edge=paid;code=code(f);notified=paid;
        }
    }
    public ShellImage.Motion motion(boolean off) {
        return ShellImage.Motion.simple((running?ShellImage.RUN:0)|(off?ShellImage.OFF:0),SPC21,edge,code);
    }
    public static boolean valid(int code) {return code==0||code>=INJECT*Q&&code<LOOP_END*Q;}
    private static int code(double f){return (int)Math.floor(f*Q);}
    private static double advance(double base,double dt) {
        double f=base+dt;
        if(f>=LOOP_END)f=LOOP_START+(f-LOOP_START)%PERIOD;
        return f;
    }
    private static float fade(double d){double k=Math.clamp(1-d/RELEASE,0,1);return (float)(k*k*(3-2*k));}

    public static Frame at(ShellImage.Motion state,long now,float partial) {
        if(state.phase()!=SPC21||state.count()==0||!valid(state.count()))return STILL;
        boolean enabled=!state.has(ShellImage.OFF);
        double age=Math.max(0,now-state.event()+(double)partial);
        double duration=state.has(ShellImage.RUN)?Math.min(age,RENEW):0;
        float authored=(float) advance(state.count()/(double)Q,duration);
        float strength=fade(age-duration);
        if(strength==0)return STILL;
        return new Frame(authored,authored,enabled?strength:0,strength,enabled);
    }
}
