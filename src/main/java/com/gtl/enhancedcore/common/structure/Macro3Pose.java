// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Objects;
import java.util.zip.GZIPInputStream;

final class Macro3Pose {
    private static final int FRAMES = 337;
    private static final float[][][] TABLE = read();

    static float get(int group, int axis, float frame) {
        if (TABLE.length == 0) {
            return 0.0F;
        } else {
            int i = Math.clamp((long)((int)frame), 0, 335);
            return TABLE[group][i][axis] + Math.clamp(frame - i, 0.0F, 1.0F) * (TABLE[group][i + 1][axis] - TABLE[group][i][axis]);
        }
    }

    private static float[][][] read() {
        try {
            float[][][] var15;
            try (DataInputStream in = new DataInputStream(
                    new BufferedInputStream(
                        new GZIPInputStream(
                            Objects.requireNonNull(
                                Macro3Pose.class
                                    .getResourceAsStream("/data/gtl_enhancedcore/structures/collision/macro_atomic_resonant_fragment_stripper.mrp3.gz")
                            )
                        )
                    )
                )) {
                if (in.readInt() != 1297240115 || in.readUnsignedShort() != 4 || in.readUnsignedShort() != 337) {
                    throw new IOException("Invalid MR-3 pose header");
                }

                float[][][] p = new float[4][337][3];

                for (float[][] poses : p) {
                    for (float[] xyz : poses) {
                        for (int axis = 0; axis < 3; axis++) {
                            float q = in.readFloat();
                            if (!Float.isFinite(q) || Math.abs(q) > 5.3F) {
                                throw new IOException("Invalid MR-3 translation");
                            }

                            xyz[axis] = q;
                        }
                    }
                }

                if (in.read() != -1) {
                    throw new IOException("Trailing MR-3 pose");
                }

                var15 = p;
            }

            return var15;
        } catch (Exception var14) {
            GTLEnhancedcore.LOGGER.warn("MR-3 poses unavailable", var14);
            return new float[0][][];
        }
    }
}
