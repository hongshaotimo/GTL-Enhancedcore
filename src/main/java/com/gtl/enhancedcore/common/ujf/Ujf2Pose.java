package com.gtl.enhancedcore.common.ujf;

import com.google.gson.stream.JsonReader;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/** Canonical absolute TRS keys in authored E/U/S coordinates. Shared by collision and rendering. */
public final class Ujf2Pose {
    public static final int FRAMES = 193;
    public static final String ROOT = "models/formed/universal_joint_factory";
    public static final String[] SOLID = {"Housing", "Index", "Chuck0", "Chuck1", "Chuck2", "Chuck3",
            "Chuck4", "Chuck5", "Chuck6", "Chuck7", "Sun", "DieL", "RamL", "DieR", "RamR"};
    private static final int STRIDE = 10;

    private Ujf2Pose() {}

    // One contiguous track per moving group. Skip the unrelated field and material definitions.
    private static final class Holder {
        static final float[][] TRACKS = read();
    }

    /** The client calls this on the asset worker. Dedicated servers remain lazy. */
    public static void prepare() {
        Objects.requireNonNull(Holder.TRACKS);
    }

    private static float[][] read() {
        float[][] tracks = new float[SOLID.length - 1][];
        try (var stream = Ujf2Pose.class.getResourceAsStream("/assets/gtl_enhancedcore/" + ROOT + ".timeline.json")) {
            if (stream == null) throw new IOException("Missing UJF timeline");
            var in = new JsonReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            String version = null;
            int fps = 0, ticks = 0;
            in.beginObject();
            while (in.hasNext()) {
                switch (in.nextName()) {
                    case "version" -> version = in.nextString();
                    case "fps" -> fps = in.nextInt();
                    case "paidTicks" -> ticks = in.nextInt();
                    case "tracks" -> {
                        in.beginObject();
                        while (in.hasNext()) {
                            int group = Arrays.asList(SOLID).indexOf(in.nextName()) - 1;
                            if (group < 0) in.skipValue();
                            else tracks[group] = track(in);
                        }
                        in.endObject();
                    }
                    default -> in.skipValue();
                }
            }
            in.endObject();
            if (!"UJF-2".equals(version) || fps != 12 || ticks != 320)
                throw new IOException("UJF timeline revision");
            for (float[] track : tracks) if (track == null) throw new IOException("Missing UJF track");
            return tracks;
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private static float[] track(JsonReader in) throws IOException {
        float[] data = new float[FRAMES * STRIDE];
        int seen = 0;
        in.beginObject();
        while (in.hasNext()) {
            int offset = switch (in.nextName()) {
                case "translation" -> 0;
                case "rotation" -> 3;
                case "scale" -> 7;
                default -> -1;
            };
            if (offset < 0) {
                in.skipValue();
                continue;
            }
            seen |= 1 << offset;
            int size = offset == 3 ? 4 : 3;
            in.beginArray();
            for (int i = offset; i < data.length; i += STRIDE) {
                in.beginArray();
                float norm = 0;
                for (int j = 0; j < size; j++) {
                    float value = Float.parseFloat(in.nextString());
                    if (!Float.isFinite(value) || offset == 7 && value <= 0) throw new IOException("Invalid UJF key");
                    data[i + j] = value;
                    if (offset == 3) norm += value * value;
                }
                if (offset == 3 && Math.abs(norm - 1) > 1e-4) throw new IOException("UJF quaternion");
                in.endArray();
            }
            in.endArray();
        }
        in.endObject();
        if (seen != (1 | (1 << 3) | (1 << 7))) throw new IOException("Missing UJF transform");
        return data;
    }

    private static final class Tmp {
        final Quaternionf a = new Quaternionf(), b = new Quaternionf();
    }

    private static final ThreadLocal<Tmp> TMP = ThreadLocal.withInitial(Tmp::new);

    public static Matrix4f sample(int group, float frame, Matrix4f dst) {
        dst.identity();
        if (group == 0) return dst;
        float[] track = Holder.TRACKS[group - 1];
        float f = Math.max(0, Math.min(FRAMES - 1, frame));
        int index = (int) f;
        int a = index * STRIDE, b = Math.min(FRAMES - 1, index + 1) * STRIDE;
        float u = f - index;
        var tmp = TMP.get();
        tmp.a.set(track[a + 3], track[a + 4], track[a + 5], track[a + 6])
                .slerp(tmp.b.set(track[b + 3], track[b + 4], track[b + 5], track[b + 6]), u).normalize();
        return dst.translation(lerp(track[a], track[b], u), lerp(track[a + 1], track[b + 1], u),
                        lerp(track[a + 2], track[b + 2], u))
                .rotate(tmp.a)
                .scale(lerp(track[a + 7], track[b + 7], u), lerp(track[a + 8], track[b + 8], u),
                        lerp(track[a + 9], track[b + 9], u));
    }

    public static float lerp(float a, float b, float u) { return a + (b - a) * u; }
}
