// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

public final class Te1Clock {
    public static final double RAMP = 30.0;
    public static final double CYCLE = 180.0;

    private Te1Clock() {
    }

    static double mod(double x, double n) {
        return x - n * Math.floor(x / n);
    }

    public static double opticalFrame(Te1Clock.State s) {
        return 84.0 + 1.2 * s.cut;
    }

    public static double rotationFrame(Te1Clock.State s) {
        return 84.0 + 1.2 * mod(s.phase - 15.0, 60.0);
    }

    public static double approachFrame(Te1Clock.State s) {
        return 48.0 + 1.2 * s.extension;
    }

    public static double checkedContact(Te1Clock.State s) {
        return Math.clamp((s.extension - 25.0) / 5.0, 0.0, 1.0);
    }

    public record State(double extension, double phase, double cut) {
        public static final Te1Clock.State IDLE = new Te1Clock.State(0.0, 0.0, 0.0);

        public Te1Clock.State advance(boolean run, double ticks) {
            double n = Math.max(0.0, ticks);
            double r = run ? Math.min(n, 30.0 - this.extension) : Math.min(n, this.extension);
            double next = this.extension + (run ? r : -r);
            double spin = this.phase + r * (this.extension + next) / 60.0 + (run ? n - r : 0.0);
            double saw = this.cut + (run ? n - r : 0.0);
            return new Te1Clock.State(next, Te1Clock.mod(spin, 180.0), Te1Clock.mod(saw, 180.0));
        }
    }
}
