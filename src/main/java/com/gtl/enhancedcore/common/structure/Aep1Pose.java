// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import org.joml.Matrix4f;

public final class Aep1Pose {
    private Aep1Pose() {
    }

    private static double ease(double p) {
        p = Math.clamp(p, 0.0, 1.0);
        return p * p * (3.0 - 2.0 * p);
    }

    private static double sweep(int group, double phase) {
        double v = phase * 4.0 / 240.0 - (group - 1) / 9.0;
        v -= Math.floor(v);
        return -2.8 + 5.6 * (ease(v / 0.42) - ease((v - 0.51) / 0.49));
    }

    public static float offsetX(int group, Aep1Clock.Frame f) {
        return group == 0 ? 0.0F : (float)(f.load() * sweep(group, f.phase()));
    }

    public static Matrix4f append(Matrix4f frame, int group, Aep1Clock.Frame f) {
        return frame.translate(offsetX(group, f), 0.0F, 0.0F);
    }

    public static float authoredOffsetX(int group, int frame) {
        double a = ease((frame - 24) / 48.0);
        double b = ease((408 - frame) / 48.0);
        return (float)(a * b * sweep(group, (frame - 72) / 1.2));
    }
}
