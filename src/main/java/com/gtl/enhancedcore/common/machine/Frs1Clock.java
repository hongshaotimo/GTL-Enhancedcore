package com.gtl.enhancedcore.common.machine;

/** Mechanical motion must agree on both sides, even after culling, low quality or a late join. */
public final class Frs1Clock {
    private Frs1Clock() {}

    public record Rotor(double shift, double load) {
        public float turns(boolean compressed, long tick, float partial) {
            int period = compressed ? 720 : 600;
            double turns = shift + (Math.floorMod(tick, period) + partial) / period;
            return (float)(turns - Math.floor(turns));
        }
    }

    public interface Reactor {
        int fusionVisualTier();
        Rotor rotor(long tick, float partial);
    }

    /**
     * Integrate the original trapezoidal load curve from the last server pulse. Only the
     * extra travel above idle speed is stored, so a free-running rotor needs no packets.
     */
    public static Rotor rotor(boolean compressed, long tick, float partial, long pulse,
                              double initialShift, double initialLoad) {
        if (pulse == Long.MIN_VALUE || tick < pulse) return new Rotor(initialShift, 0);
        int hold = compressed ? 20 : 18, rise = compressed ? 9 : 8, fall = compressed ? 14 : 12;
        double delta = tick - pulse + partial;
        double driven = Math.min(hold, delta);
        double ramp = Math.min(driven, rise * (1. - initialLoad));
        double peak = Math.min(1., initialLoad + ramp / rise);
        double coast = Math.min(Math.max(0., delta - hold), peak * fall);
        double load = Math.max(0., peak - coast / fall);
        double work = ramp * (initialLoad + peak) * .5 + (driven - ramp) * peak + coast * (peak + load) * .5;
        double shift = initialShift + work / (compressed ? 144. : 120.);
        return new Rotor(shift - Math.floor(shift), load);
    }

}
