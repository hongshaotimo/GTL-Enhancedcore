package com.gtl.enhancedcore.client.renderer;

public final class StellarVortexSpinRegression {
    private StellarVortexSpinRegression() {}

    public static int run() {
        if (StellarVortexMotion.ticks(0, 1, .5F) != 479.5F || StellarVortexMotion.ticks(482, 2, 0) != 0)
            throw new AssertionError("Two Shores must loop every 480 ticks");
        if (StellarVortexMotion.visible(2, 3, 63) || !StellarVortexMotion.visible(2, 3, 64)
                || StellarVortexMotion.visible(1, 0, 64) || !StellarVortexMotion.visible(0, 0, 0))
            throw new AssertionError("Meridian, power and array visibility");
        return 2;
    }
}
