package com.gtl.enhancedcore.client.renderer;

/** Visibility groups written by import_stellar_shores.py. */
final class StellarVortexMotion {
    private StellarVortexMotion() {}

    static boolean visible(int mode, int quality, int arrays) {
        return switch (mode) {
            case 0 -> true; // formed meridian
            case 2 -> quality > 0 && arrays == 64;
            case 4 -> quality >= 2; // fine dust and survey arcs
            default -> quality > 0;
        };
    }

    static float ticks(long now, long start, float partial) {
        return (Math.floorMod(now - start, 480) + partial) % 480;
    }
}
