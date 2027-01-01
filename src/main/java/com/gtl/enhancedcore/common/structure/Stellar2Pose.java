// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Objects;
import java.util.zip.GZIPInputStream;

public final class Stellar2Pose {
    private static final float[][] CURVE = load();
    static final String ROOT = "/data/gtl_enhancedcore/structures/collision/star_ultimate_material_forge_factory.";

    private Stellar2Pose() {
    }

    private static float[][] load() {
        try {
            float[][] var8;
            try (DataInputStream in = new DataInputStream(
                    new BufferedInputStream(
                        new GZIPInputStream(
                            Objects.requireNonNull(
                                Stellar2Pose.class
                                    .getResourceAsStream("/data/gtl_enhancedcore/structures/collision/star_ultimate_material_forge_factory.sfp2.gz")
                            )
                        )
                    )
                )) {
                if (in.readInt() != 1397116978 || in.readUnsignedShort() != 4 || in.readUnsignedShort() != 361) {
                    throw new IOException("Invalid SF-2 pose");
                }

                float[][] vals = new float[4][361];

                for (int g = 1; g < 4; g++) {
                    for (int i = 0; i <= 360; i++) {
                        float v = in.readFloat();
                        if (!Float.isFinite(v) || v < -20.001 || v > 0.001) {
                            throw new IOException("Invalid SF-2 travel");
                        }

                        vals[g][i] = v;
                    }
                }

                if (in.read() != -1) {
                    throw new IOException("Trailing SF-2 pose bytes");
                }

                var8 = vals;
            }

            return var8;
        } catch (Exception var7) {
            GTLEnhancedcore.LOGGER.warn("SF-2 pose unavailable", var7);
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

    public static float offset(int group, Stellar2Clock.Frame f) {
        float base = sample(group, 312.0F);
        return base + f.amount() * (sample(group, f.frame()) - base);
    }
}
