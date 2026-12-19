package com.gtl.enhancedcore.common.throne;

import java.util.List;

/** Integer grid offsets in the host's LEFT, UP, FRONT pattern basis. */
public final class ThronePlan {
    public static final String HOST = "forge_of_the_antichrist";
    public static final List<String> TYPES = List.of(HOST, "helioflare_power_forge", "heliofluix_melting_core",
            "heliofusion_exoticizer", "heliothermal_plasma_fabricator", "heliophase_leyline_crystallizer");
    public static final List<String> OFFERS = List.of("avaritia:neutron_ring", "sgjourney:universe_stargate",
            "avaritia:infinity_ring", "avaritia:infinity_umbrella");
    public static final String REWARD = "gtceu:creative_chest";
    public static final List<String> EVENTS = List.of("docked", "chorus", "zenith", "minted");
    public static final int CAPACITY = 16, FULL = 14_400;
    public static final Offset STAR = new Offset(0, 81, -108), MODULE = new Offset(0, 7, -7);
    public static final int PLINTH_Y = 5, PLINTH_Z = -25;
    private static final int[] LENSES = {-13, -6, 6, 13};
    private static final int[] EXAMPLE = {1,3,5,2,2,5,3,1,4,2,1,3,3,1,2,4};
    public record Offset(int x, int y, int z) {
        public Offset add(Offset b) { return new Offset(x + b.x, y + b.y, z + b.z); }
        public Offset negate() { return new Offset(-x, -y, -z); }
    }
    private static final Offset[] GRID = new Offset[CAPACITY];
    static {
        for (int j = 0; j < CAPACITY; j++)
            GRID[j] = new Offset((51 + 19 * (j & 3)) * ((j & 4) == 0 ? -1 : 1),
                    j < 8 ? 5 : 27, j < 8 ? -22 : -61);
    }
    private ThronePlan() {}
    public static Offset seat(int j) { return GRID[j]; }
    public static int example(int j) { return EXAMPLE[j]; }
    public static Offset altar(int j) { return new Offset(LENSES[j], PLINTH_Y, PLINTH_Z); }
    public static int seatAt(Offset candidate) {
        for (int k = 0; k < CAPACITY; k++) if (GRID[k].equals(candidate)) return k;
        return -1;
    }
    public static boolean full(long elapsed, boolean workingOrHeld) { return workingOrHeld && elapsed >= FULL; }

    /** Distinct 3 x 3 cell prisms. Positions are relative to the centre of the controller block. */
    public static int offerSite(double x, double y, double z) {
        if (!Double.isFinite(x + y + z) || y < PLINTH_Y - .501 || y >= PLINTH_Y + 1.35 ||
                Math.abs(z - PLINTH_Z) >= 1.5) return -1;
        for (int j = 0; j < LENSES.length; j++) if (Math.abs(x - LENSES[j]) < 1.5) return j;
        return -1;
    }
    /** Three bits per seat. A zero value means that the seat is not linked. */
    public static int type(long seats, int j) {
        if (j < 0 || j >= CAPACITY) throw new IndexOutOfBoundsException();
        int k = (int) (seats >>> (j * 3)) & 7;
        return k < TYPES.size() ? k : 0;
    }
    public static long set(long seats, int j, int type) {
        if (j < 0 || j >= CAPACITY || type < 0 || type >= TYPES.size()) throw new IllegalArgumentException();
        return (seats & ~(7L << (3 * j))) | ((long) type << (3 * j));
    }
    public static int mask(long seats) {
        int bits = 0;
        for (int j = 0; j < CAPACITY; j++) if (type(seats, j) != 0) bits |= 1 << j;
        return bits;
    }
    public static int milestones(boolean formed, long seats, boolean full, boolean minted) {
        if (!formed) return 0;
        int n = Integer.bitCount(mask(seats));
        return (n >= 1 ? 1 : 0) | (n >= 2 ? 2 : 0) | (full ? 4 : 0) | (minted ? 8 : 0);
    }
    /** Consecutive populated connectors on one terrace. Index zero in GLSL means no outgoing link. */
    public static int successor(long seats, int j) {
        if (type(seats, j) == 0) return 0;
        int step = (j & 4) == 0 ? -1 : 1;
        for (int i = j + step; (i >> 2) == (j >> 2); i += step)
            if (type(seats, i) > 0) return i + 1;
        return 0;
    }
}
