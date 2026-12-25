package com.gtl.enhancedcore.common.machine;

/** Mechanical motion must agree on both sides, even after culling, low quality or a late join. */
public final class FittingMotion {
    private FittingMotion() {}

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

    /** Remaining travel of an activator shuttle after one paid work pulse (ten-tick tail). */
    public static double shuttle(long now, float partial, long pulse, int height, double initial) {
        if (pulse == Long.MIN_VALUE || now < pulse) return initial;
        double age = Math.min(10., now - pulse + partial);
        int i = Math.min(10, (int)age);
        double travel = Math.min(i, 5);
        if (i > 5) travel += (i - 5) * (16 - i) / 12.;
        travel += (age - i) * Math.min(1., (10 - i) / 6.);
        double t = initial + travel / Math.max(100., Math.ceil(12. * (height - 2.96)));
        return t - Math.floor(t);
    }

    public static float collider(long now, float partial, long start, long paid) {
        if (start == Spq4Presentation.NONE || paid == Spq4Presentation.NONE || paid > now + 6 || now < start)
            return 0;
        int period = Spq4Presentation.PERIOD;
        double elapsed = now - start + partial;
        if (elapsed >= period) {
            if (elapsed >= 2 * period || paid < start + period - Spq4Presentation.RENEW) return 0;
            elapsed -= period;
        }
        return (float)(elapsed / period);
    }
}
