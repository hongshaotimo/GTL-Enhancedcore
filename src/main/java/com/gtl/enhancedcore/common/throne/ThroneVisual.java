package com.gtl.enhancedcore.common.throne;

/** World, mechanical and ending clocks. Time is measured in server game ticks, not elapsed wall time. */
public final class ThroneVisual {
    public static final long NONE = Long.MIN_VALUE;
    public record Heart(float heat, float y, float z, float edge, float yaw) {}
    public record Pose(float seconds, float frame, float phase, float press, float strike,
                       boolean moving, boolean full, boolean optics, Heart heart) {}
    private static final float[] LIFT = {0f, .083333333f, .125f, .152777778f, .18f, .22222f, .278f, .38889f, .53f, .70f, .89f, 1f};
    private static final float[] SLIDE = {0f, .04f, .12f, .31f, .64f, 1f, .914f, .975f, .972f, .51f, .024f, 0f};
    private ThroneVisual() {}
    private static float clamp(float t) { return Math.max(0f, Math.min(1f, t)); }
    private static float eased(float t) { t = clamp(t); return t * t * (3f - 2f * t); }
    private static float press(float f) {
        for (int i = 1; i < SLIDE.length; i++) {
            if (f <= LIFT[i]) {
                float t = (f - LIFT[i-1]) / (LIFT[i] - LIFT[i-1]);
                return SLIDE[i-1] + t * (SLIDE[i] - SLIDE[i-1]);
            }
        }
        return 0;
    }
    public static Heart heart(float tick) {
        if (tick < 0 || tick >= 240) return new Heart(1, 0, 0, 0, 0);
        if (tick >= 140) {
            float size = .037f + .963f * (float) Math.min(1., Math.pow((tick - 140.) / 62., .52));
            return new Heart(size, 0, 0, 0, 0);
        }
        float heat = 1f - (float) Math.min(1., Math.pow(tick / 56., 1.71));
        float a = clamp((tick - 57f) / 81f);
        float y = -75.9f * eased((a - .399f) / .601f) + 5.7f * (float) Math.sin(Math.PI * clamp(a / .67f));
        float edge = (.91f + 12.71f * (1f - eased((a - .302f) / .688f))) * eased((tick - 32f) / 26f);
        float yaw = (float) (Math.PI * 1.5 * (1f - eased(a))) + .84f * (1f - eased((tick - 32f) / 25f));
        return new Heart(heat, y, 83f * eased(a / .813f), edge, yaw);
    }

    /** An impulse commits the current 60 tick mechanical stroke. Adjacent work does not restart it. */
    public static final class Clock {
        private long start = NONE, last = NONE;
        public void pulse(long tick) {
            if (start == NONE || tick < last) start = tick;
            else if (tick > last + 1 && tick >= until()) start = tick - (until() - start) % 240;
            last = tick;
        }
        public long start() { return start; }
        public long until() { return start == NONE ? NONE : start + ((last - start) / 60 + 1) * 60; }
        public boolean working(long tick) { return start != NONE && tick >= start && tick < until(); }
        public void reset() { start = last = NONE; }
    }
    public static Pose pose(long tick, float sub, long start, long until, boolean formed,
                            boolean full, int quality, float rite) {
        boolean move = formed && start != NONE && tick >= start && tick < until;
        sub = Math.max(0f, Math.min(.99999f, sub));
        float world = (Math.floorMod(tick, 960) + sub) / 20f;
        float f = move ? (Math.floorMod(tick - start, 240) + sub)
                : formed && start != NONE && tick >= until ? Math.floorMod(until - start, 240) : 0f;
        float a = (f % 60f) / 60f;
        float age = a - 2f/9f;
        if (age < 0f) age += 1f;
        float j = move ? (float) Math.exp(-age * 24.42) : 0f;
        return new Pose(world, Math.min(287.99997f, f * 1.2f), a, press(a), j, move, formed && full,
                formed && quality > 0, heart(formed ? rite : -1));
    }
    public static float flash(long tick, float sub, long changed) {
        if (changed == NONE || tick < changed) return 0;
        return Math.max(0f, 1f - (tick - changed + sub) / 16f);
    }
}
