// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Objects;
import java.util.zip.GZIPInputStream;

public final class Mass1Pose {
    private static final float[][] CURVE = load();
    static final String ROOT = "/data/gtl_enhancedcore/structures/collision/a_mass_fabricator.";

    private Mass1Pose() {
    }

    private static float[][] load() {
        try {
            float[][] var8;
            try (DataInputStream in = new DataInputStream(
                    new BufferedInputStream(
                        new GZIPInputStream(
                            Objects.requireNonNull(Mass1Pose.class.getResourceAsStream("/data/gtl_enhancedcore/structures/collision/a_mass_fabricator.amp1.gz"))
                        )
                    )
                )) {
                if (in.readInt() != 1095585841 || in.readUnsignedShort() != 7 || in.readUnsignedShort() != 361) {
                    throw new IOException("Invalid AM-1 pose");
                }

                float[][] vals = new float[7][361];

                for (int g = 1; g < 7; g++) {
                    for (int i = 0; i <= 360; i++) {
                        float v = in.readFloat();
                        if (!Float.isFinite(v) || v < -0.001 || v > (g <= 2 ? 67.001 : 32.001)) {
                            throw new IOException("Invalid AM-1 travel");
                        }

                        vals[g][i] = v;
                    }
                }

                if (in.read() != -1) {
                    throw new IOException("Trailing AM-1 pose bytes");
                }

                var8 = vals;
            }

            return var8;
        } catch (Exception var7) {
            GTLEnhancedcore.LOGGER.warn("AM-1 pose unavailable", var7);
            return null;
        }
    }

    static boolean ready() {
        return CURVE != null;
    }

    public static float sample(int group, float frame) {
        if (CURVE == null) {
            return 0.0F;
        } else {
            float f = Math.clamp(frame, 0.0F, 360.0F);
            int i = Math.min(359, (int)f);
            float[] track = CURVE[group];
            return track[i] + (f - i) * (track[i + 1] - track[i]);
        }
    }

    public static float volume(int chamber, Mass1Clock.Frame f) {
        return offset(1 + 2 * chamber, f) / (chamber == 0 ? 67.0F : 32.0F);
    }

    public static float offset(int group, Mass1Clock.Frame f) {
        float base = sample(group, 312.0F);
        return base + f.amount() * (sample(group, f.frame()) - base);
    }
}
