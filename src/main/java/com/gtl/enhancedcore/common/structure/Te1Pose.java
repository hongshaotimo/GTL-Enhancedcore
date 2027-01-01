// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import org.joml.Quaternionf;
import org.slf4j.LoggerFactory;

public final class Te1Pose {
    public static final String NAME = "titan_crip_earthbore";

    private Te1Pose() {
    }

    public static void warm() {
        CompletableFuture<Te1Pose.Data> ready = Te1Pose.Load.DATA;
    }

    public static boolean ready() {
        return Te1Pose.Load.DATA.getNow(null) != null;
    }

    public static float translation(float frame) {
        Te1Pose.Data data = Te1Pose.Load.DATA.getNow(null);
        return data == null ? 9.46F : y(data, frame);
    }

    private static float y(Te1Pose.Data d, float fr) {
        int i = Math.clamp((long)((int)fr), 0, 359);
        return d.y[i] + Math.clamp(fr - i, 0.0F, 1.0F) * (d.y[i + 1] - d.y[i]);
    }

    public static float height(Te1Clock.State state) {
        Te1Pose.Data d = Te1Pose.Load.DATA.getNow(null);
        if (d == null) {
            return 9.46F;
        } else {
            float g = (float)state.extension() / 30.0F;
            g *= g * (3.0F - 2.0F * g);
            return Math.clamp(y(d, (float)Te1Clock.approachFrame(state)) + g * (y(d, (float)Te1Clock.opticalFrame(state)) - d.y[84]), d.y[93], d.y[16]);
        }
    }

    public static Quaternionf rotation(int group, Te1Clock.State s, Quaternionf dst) {
        Te1Pose.Data d = Te1Pose.Load.DATA.getNow(null);
        if (d != null && group >= 2 && s.phase() != 0.0) {
            float f = (float)Te1Clock.rotationFrame(s);
            int i = (int)f;
            return dst.set(d.q[group - 1][i]).slerp(d.q[group - 1][i + 1], f - i).normalize();
        } else {
            return dst.identity();
        }
    }

    private static Te1Pose.Data read() {
        String path = "/assets/gtl_enhancedcore/models/formed/titan_crip_earthbore.bin.gz";

        try {
            Te1Pose.Data var16;
            try (ModelPoseStream in = ModelPoseStream.open(path)) {
                require(in.readInt() == 1397247281 && in.readUnsignedShort() == 4 && in.readUnsignedShort() == 1 && in.readUnsignedShort() == 3);
                int total = 0;

                for (int i = 0; i < 4; i++) {
                    int n = in.readInt();
                    int j = in.readInt();
                    require(n > 0 && n < 200000 && j > 0 && j < 900000 && j % 3 == 0);
                    total += j;
                    in.skipGeometry(n, j);
                }

                require(total == 211254);
                float[] y = new float[361];
                Quaternionf[][] q = new Quaternionf[3][361];

                for (int group = 1; group <= 3; group++) {
                    require(
                        in.readShort() == -1
                            && in.readShort() == group
                            && in.readUnsignedByte() == 0
                            && in.readUnsignedByte() == group - 1
                            && in.readUnsignedShort() == 361
                    );

                    for (int i = 0; i < 361; i++) {
                        float x = in.readFloat();
                        float height = in.readFloat();
                        float z = in.readFloat();
                        require(x == 0.0F && z == 0.0F && Float.isFinite(height) && height >= 0.659F && height <= 9.461F);
                        if (group == 1) {
                            y[i] = height;
                        } else {
                            require(Math.abs(y[i] - height) < 1.0E-6F);
                        }
                    }

                    require(in.readUnsignedShort() == 361);

                    for (int ix = 0; ix < 361; ix++) {
                        Quaternionf v = new Quaternionf(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat());
                        require(v.x == 0.0F && v.z == 0.0F && Float.isFinite(v.y) && Float.isFinite(v.w) && Math.abs(v.lengthSquared() - 1.0F) < 2.0E-6F);
                        q[group - 1][ix] = v.normalize();
                    }

                    require(in.readUnsignedShort() == 1 && in.readFloat() == 1.0F && in.readFloat() == 1.0F && in.readFloat() == 1.0F);
                }

                require(in.read() == -1 && Math.abs(y[16] - 9.46) < 1.0E-5 && Math.abs(y[93] - 0.66) < 1.0E-5);
                var16 = new Te1Pose.Data(y, q);
            }

            return var16;
        } catch (RuntimeException | IOException var12) {
            LoggerFactory.getLogger("gtl_enhancedcore/TE-1").warn("TE-1 motion unavailable; using native geometry", var12);
            return null;
        }
    }

    private static void require(boolean ok) throws IOException {
        if (!ok) {
            throw new IOException("Invalid TE-1 SHM1 animation");
        }
    }

    private record Data(float[] y, Quaternionf[][] q) {
    }

    private static final class Load {
        static final CompletableFuture<Te1Pose.Data> DATA = CompletableFuture.supplyAsync(Te1Pose::read);
    }
}
