package com.gtl.enhancedcore.common.structure;

/** DC-1 uses an exact fixed-point accumulator: 450/18 on opening, 450/25 on return.
 * Clock is the server's game time, never day time, recipe progress or wall time. */
public record GateFrame(long time, boolean working, int hold, int charge, int previous) {
    public static final int FULL=450;
    public GateFrame {
        if (hold<0 || hold>48 || charge<0 || charge>FULL || previous<0 || previous>FULL)
            throw new IllegalArgumentException("Invalid DC-1 animation state");
    }
    public static GateFrame idle(long t) { return new GateFrame(t,false,0,0,0); }
    public GateFrame next(long t,boolean active) {
        int h=active ? 48 : Math.max(0,hold-1);
        return new GateFrame(t,active,h,Math.max(0,Math.min(FULL,charge+(h>0 ? 25 : -18))),charge);
    }
    /** Advance a snapshot in O(1), including across a late chunk packet or a long pause. */
    public GateFrame at(long tick) {
        if (tick<=time) return this;
        int d=(int)Math.min(100,tick-time);
        return new GateFrame(tick,working,working ? 48 : Math.max(0,hold-d),advance(d),advance(d-1));
    }
    private int advance(int d) {
        int rise=working ? d : Math.min(d,Math.max(hold-1,0));
        return Math.max(0,Math.min(FULL,charge+25*rise)-18*(d-rise));
    }
    public float drive(float partial) { return (previous+(charge-previous)*partial)/FULL; }
    public static float seconds(long tick,float partial) { return (Math.floorMod(tick,640)+partial)/20f; }
}
