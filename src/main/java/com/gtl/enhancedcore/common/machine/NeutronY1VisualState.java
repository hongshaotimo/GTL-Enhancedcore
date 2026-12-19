package com.gtl.enhancedcore.common.machine;

/**
 * Client-local animation clock for the ordinary activator. One per dimension+position+formation.
 * Inputs are server-confirmed activity events, not the native working boolean or an energy comparison.
 * There are no writes to the machine, inventory, recipe, maintenance or energy state.
 */
public final class NeutronY1VisualState {
    public enum Event { IDLE, ADVANCED, BLOCKED, INSUFFICIENT, STOP, SUSPEND }
    private int height, tail;
    private float work, charging, stored;
    private double phase, speed;

    public void reset() {
        height = tail = 0;
        work = charging = stored = 0;
        phase = speed = 0.0;
    }

    /** Call once per client game tick, never once per renderer pass. Advance before snapshotting. */
    public void tick(boolean loadedAndFormed, int h, int nativeEV, boolean acceleratorPaid,
                     Event event, boolean effects) {
        if (!loadedAndFormed || h < 4 || h > 200) {
            reset();
            return;
        }
        if (height != h || !effects) reset();
        height = h;
        if (!effects) return;
        stored = (float) Math.max(0, Math.min(1, nativeEV / 1_200_000_000.0));
        charging = acceleratorPaid ? 1 : 0;
        if (event != Event.IDLE && event != Event.ADVANCED) {
            if (event == Event.STOP || event == Event.SUSPEND) charging = 0;
            work = 0;
            tail = 0;
            speed = 0.0;
            return;
        }
        if (event == Event.ADVANCED) tail = 10;
        work = Math.min(1f, tail / 6f);
        speed = work / Math.max(100., Math.ceil(12. * (height - 2.96)));
        phase += speed;
        phase -= Math.floor(phase);
        if (tail > 0) --tail;
    }
    public int height() { return height; }
    public float charge() { return charging; }
    public float energy() { return stored; }
    public float work() { return work; }
    public float phase(float partialTick) {
        double t = phase + Math.max(0, Math.min(1, partialTick)) * speed;
        return (float) (t - Math.floor(t));
    }
}

