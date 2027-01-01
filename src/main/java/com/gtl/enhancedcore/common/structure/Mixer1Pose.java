// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import org.joml.Matrix4f;

public final class Mixer1Pose {
    private static final int[] TURNS = new int[]{0, 2, -2, 3};
    private static final int[] X = new int[]{0, 54, -54, 0};
    private static final int[] Z = new int[]{0, 0, 0, 14};

    private Mixer1Pose() {
    }

    public static int x(int group) {
        return X[group];
    }

    public static int z(int group) {
        return Z[group];
    }

    public static boolean aboutY(int group) {
        return group == 3;
    }

    public static double angle(int group, double phase) {
        return (Math.PI * 2) * TURNS[group] * phase / 180.0;
    }

    public static Matrix4f append(Matrix4f frame, int group, double phase) {
        frame.translate(x(group), 0.0F, z(group));
        float angle = (float)angle(group, phase);
        return aboutY(group) ? frame.rotateY(angle) : frame.rotateZ(angle);
    }

    public static boolean quaternion(int group, int sample, float x, float y, float z, float w) {
        double t = sample / 24.0;
        double a = Math.clamp(t - 2.0, 0.0, 1.0);
        double b = Math.clamp(t - 12.0, 0.0, 1.0);
        double ticks = 20.0 * (0.5 * a * a + Math.clamp(t - 3.0, 0.0, 9.0) + b - 0.5 * b * b);
        double h = 0.5 * angle(group, ticks);
        double q = Math.sin(h);
        return Math.abs(x) < 1.0E-6
            && Math.abs(y - (aboutY(group) ? q : 0.0)) < 1.0E-6
            && Math.abs(z - (aboutY(group) ? 0.0 : q)) < 1.0E-6
            && Math.abs(w - Math.cos(h)) < 1.0E-6;
    }
}
