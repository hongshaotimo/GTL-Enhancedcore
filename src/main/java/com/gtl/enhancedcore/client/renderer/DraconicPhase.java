package com.gtl.enhancedcore.client.renderer;

/** One formed-state cycle drives the casing inlays, the induction streams and the optical core. */
record DraconicPhase(double index, float tick, float collapse, float birth, float scale, float power,
                     float horizon, float clock, float signal, float breath, boolean creating) {
    static DraconicPhase at(double time) {
        double index = Math.floor(time / 300.0);
        float tick = (float) (time - 300.0 * index);
        float collapse = unit((tick - 160) / 40), birth = unit((tick - 200) / 100);
        boolean creating = tick >= 200;
        float scale = creating ? mix(.07F, .96F, smooth(birth / .78F))
                : mix(mix(.96F, 1.04F, smooth(tick / 160)), .07F, smooth(collapse));
        float power = creating ? mix(.16F, 1, smooth(birth)) : mix(1, .16F, smooth(collapse));
        float horizon = creating ? smooth((birth - .46F) / .46F) : 1;
        float clock = (float) ((time % 1600.0) / 1600.0 * 2 * Math.PI);
        // Three slow breaths per cycle; placement and ring rotation never reset the signal.
        float signal = (tick % 100) / 100;
        float breath = wave(signal);
        return new DraconicPhase(index, tick, collapse, birth, scale, power, horizon, clock, signal, breath, creating);
    }

    float lampPower() { return mix(.72F, 1, power) * mix(.24F, 1, breath); }

    float flow(float x, float y, float z) {
        // Same machine-space front as the casing shader, continued through the aperture streams.
        return wave(signal - (.61F * (float) Math.sqrt(x*x + y*y + z*z) + .29F*x + .34F*y - .24F*z) / 70);
    }

    private static float wave(float phase) { return .5F - .5F * (float) Math.cos(phase * (2 * Math.PI)); }

    static float unit(float x) { return Math.max(0, Math.min(1, x)); }
    static float smooth(float x) { float t = unit(x); return t*t*(3-2*t); }
    static float mix(float a, float b, float t) { return a + (b-a)*t; }
}
