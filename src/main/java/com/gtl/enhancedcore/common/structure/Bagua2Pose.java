// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.DataInputStream;
import java.io.IOException;
import org.joml.Matrix4f;

public final class Bagua2Pose {
    private static final String PATH = "/data/gtl_enhancedcore/structures/motion/fuxi_bagua_heaven_forging_furnace.fxa2";
    private static final int N = 361;
    static final float JAW = 6.2F;
    static final float HAMMER = 12.4F;
    private static final float D = (float)Math.sqrt(0.5);
    private static final float[] X = new float[]{0.0F, D, 1.0F, D, 0.0F, -D, -1.0F, -D};
    private static final float[] Z = new float[]{1.0F, D, 0.0F, -D, -1.0F, -D, 0.0F, D};

    private static Bagua2Pose.Keys read() {
        try {
            Bagua2Pose.Keys var7;
            try (DataInputStream in = new DataInputStream(
                    Bagua2Pose.class.getResourceAsStream("/data/gtl_enhancedcore/structures/motion/fuxi_bagua_heaven_forging_furnace.fxa2")
                )) {
                if (in.readInt() != 1180188978 || in.readUnsignedShort() != 361) {
                    throw new IOException("Bad FX-2 pose data");
                }

                float[] j = new float[361];
                float[] h = new float[361];

                for (int f = 0; f < 361; f++) {
                    j[f] = in.readFloat();
                    h[f] = in.readFloat();
                    if (!Float.isFinite(j[f]) || j[f] < 0.0F || j[f] > 6.2F || !Float.isFinite(h[f]) || h[f] < 0.0F || h[f] > 12.4F) {
                        throw new IOException("Invalid FX-2 displacement");
                    }
                }

                if (in.read() != -1) {
                    throw new IOException("Trailing FX-2 pose bytes");
                }

                var7 = new Bagua2Pose.Keys(j, h);
            }

            return var7;
        } catch (Exception var6) {
            GTLEnhancedcore.LOGGER.warn("FX-2 pose data missing; preserving structure blocks", var6);
            return null;
        }
    }

    public static boolean ready() {
        return Bagua2Pose.Loader.KEYS != null;
    }

    private static float lerp(float[] a, float f) {
        int i = Math.clamp((long)((int)f), 0, 359);
        return (a[i + 1] - a[i]) * (f - i) + a[i];
    }

    public static float jaw(Bagua2Clock.Frame f) {
        return f.intensity() != 0.0F && ready() ? 6.2F + (lerp(Bagua2Pose.Loader.KEYS.jaw, f.fieldFrame()) - 6.2F) * f.intensity() : 6.2F;
    }

    public static float hammer(Bagua2Clock.Frame f) {
        return f.intensity() != 0.0F && ready() ? 12.4F + (lerp(Bagua2Pose.Loader.KEYS.hammer, f.fieldFrame()) - 12.4F) * f.intensity() : 12.4F;
    }

    public static float x(int group, float jaw) {
        return group >= 2 ? X[group - 2] * jaw : 0.0F;
    }

    public static float z(int group, float jaw) {
        return group >= 2 ? Z[group - 2] * jaw : 0.0F;
    }

    public static Matrix4f append(Matrix4f m, int group, Bagua2Clock.Frame pose) {
        if (group == 1) {
            return m.translate(0.0F, hammer(pose), 0.0F);
        } else {
            float j = jaw(pose);
            return group >= 2 ? m.translate(x(group, j), 0.0F, z(group, j)) : m;
        }
    }

    private record Keys(float[] jaw, float[] hammer) {
    }

    private static final class Loader {
        static final Bagua2Pose.Keys KEYS = Bagua2Pose.read();
    }
}
