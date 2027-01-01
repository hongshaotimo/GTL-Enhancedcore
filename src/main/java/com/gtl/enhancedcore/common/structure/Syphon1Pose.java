// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import org.joml.Matrix4f;

public final class Syphon1Pose {
    private static final int[] TURNS = new int[]{0, -5, 6, -7, 5, -6, 7, -5, 6, -7};
    private static final int[] X = new int[]{0, -20, 0, 20, -20, 0, 20, -20, 0, 20};
    private static final int[] Y = new int[]{0, 17, 17, 17, 26, 26, 26, 35, 35, 35};
    private static final int[] Z = new int[]{0, 20, 20, 20, 0, 0, 0, -20, -20, -20};

    private Syphon1Pose() {
    }

    public static int x(int group) {
        return X[group];
    }

    public static int y(int group) {
        return Y[group];
    }

    public static int z(int group) {
        return Z[group];
    }

    public static boolean aboutY(int group) {
        return true;
    }

    public static double angle(int group, double phase) {
        return (Math.PI * 2) * TURNS[group] * phase / 180.0;
    }

    public static Matrix4f append(Matrix4f frame, int group, double phase) {
        frame.translate(x(group), y(group), z(group));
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
