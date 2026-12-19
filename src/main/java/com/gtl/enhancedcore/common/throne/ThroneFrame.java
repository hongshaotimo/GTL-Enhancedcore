package com.gtl.enhancedcore.common.throne;

/** Immutable, sparsely transmitted frame. Flash ages are 16 four-bit counters, never item data. */
public record ThroneFrame(long time, long start, long until, long seats, int active, long flashes,
                          boolean full, boolean ready, int seals, int rite, boolean ticking) {
    public static final ThroneFrame ZERO = new ThroneFrame(ThroneVisual.NONE, ThroneVisual.NONE, ThroneVisual.NONE,
            0, 0, 0, false, false, 0, -1, false);
    public boolean current(long now) {
        return time != ThroneVisual.NONE && now >= time - 60 && now - time <= 100;
    }
    public float eventTime(long tick, float sub) {
        if (rite < 0 || !ticking) return rite;
        float a = Math.max(0L, tick - time) + sub;
        return Math.min(rite + a, rite < ThroneRitual.SHRINK ? 139.99f : 239.99f);
    }
    public float flash(int j, long tick, float sub) {
        int left = (int) (flashes >>> (4 * j)) & 15;
        return Math.max(0f, left - Math.max(0L, tick - time) - sub) / 15f;
    }
    public boolean shouldSend(ThroneFrame prev) {
        if (prev.time == ThroneVisual.NONE || time < prev.time || time - prev.time >= 30 ||
                start != prev.start || until != prev.until || seats != prev.seats || active != prev.active ||
                (seats == 0 && flashes > prev.flashes) ||
                full != prev.full || ready != prev.ready || seals != prev.seals || ticking != prev.ticking) return true;
        if (rite < 0 || prev.rite < 0 || !ticking) return rite != prev.rite;
        return (rite >= 140) != (prev.rite >= 140) || rite != prev.rite + time - prev.time || time - prev.time >= 10;
    }
}
