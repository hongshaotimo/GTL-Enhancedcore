package com.gtl.enhancedcore.common.machine.ore;

/** One mechanical time base for the server, the client's collision iterator and the renderer. */
public record OreMotion(float rotor, float mineral, float vanes, float load, float seconds) {
    public static final OreMotion REST = new OreMotion(0, 0, 0, 0, 0);
    private static final int RAMP = 8, COAST = 20;
    static final int TRAIL = 72;
    private static final double TAU = Math.PI * 2;

    private static double accelerationIntegral(double ticks, int span) {
        double u = Math.clamp(ticks / span, 0, 1);
        return span * u * u * u * (1 - .5 * u) + Math.max(0, ticks - span);
    }

    static double travel(double now, long start, long stop, double origin) {
        if (stop <= start) return origin;
        double t = Math.clamp(now, start, stop);
        return origin + accelerationIntegral(t - start, RAMP) -
                accelerationIntegral(t - stop + COAST, COAST);
    }

    static OreMotion sample(double now, long start, long stop, double origin) {
        double spin = travel(now, start, stop, origin);
        double u = Math.clamp(Math.min((now - start) / RAMP, (stop - now) / COAST), 0, 1);
        return new OreMotion(turn(spin, 60), turn(now + spin * 4, 1200),
                -turn(now + spin * 3, 720), (float) (u * u * (3 - 2 * u)), (float) ((now % 24000) / 20.0));
    }

    private static float turn(double tick, int period) {
        return (float) ((tick % period) * TAU / period);
    }

    public float angle(int part) {
        return switch (part) {
            case 1 -> rotor;
            case 2 -> mineral;
            case 3 -> vanes;
            default -> 0;
        };
    }
}
