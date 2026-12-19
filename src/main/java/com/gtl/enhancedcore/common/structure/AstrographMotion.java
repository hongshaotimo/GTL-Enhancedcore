package com.gtl.enhancedcore.common.structure;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.DataInputStream;
import java.io.IOException;

/** AA-1 SHM1 tracks. Both sides sample the exported pivot and shortest quaternion arc. */
public final class AstrographMotion {
    public static final int PERIOD = 480, COSMOS = 1440, FIXED = 7, OPTICS = 12, COUNT = 48;
    public static final String PATH = "models/formed/arcanic_astrograph.bin.gz";
    private static final int FRAMES = 576;
    public final int[] tags = new int[COUNT];
    private final Track[] tracks = new Track[OPTICS - FIXED];
    private record Track(float[] translation, float[] rotation, float[] scale) {}

    public static void header(DataInputStream in) throws IOException {
        if (in.readInt() != 0x53484d31 || in.readUnsignedShort() != COUNT
                || in.readUnsignedShort() != FIXED || in.readUnsignedShort() != COUNT - FIXED)
            throw new IOException("Invalid AA-1 SHM1 header");
    }

    public AstrographMotion(DataInputStream in) throws IOException {
        for (int mesh = FIXED; mesh < COUNT; mesh++) {
            int kind = mesh >= OPTICS ? 1 : 0;
            if (in.readShort() != -1 || in.readShort() != mesh || in.readUnsignedByte() != kind) throw new IOException("Invalid AA-1 node " + mesh);
            tags[mesh] = in.readUnsignedByte();
            var track = new Track(read(in, 3), read(in, 4), read(in, 3));
            if (mesh < OPTICS) tracks[mesh - FIXED] = track;
        }
        if (in.read() != -1) throw new IOException("Unexpected AA-1 trailing data");
    }

    private static float[] read(DataInputStream in, int width) throws IOException {
        int keys = in.readUnsignedShort();
        if (keys != 1 && keys != FRAMES + 1) throw new IOException("Invalid AA-1 keys");
        float[] data = new float[keys * width];
        for (int i = 0; i < data.length; i++) {
            data[i] = in.readFloat();
            if (!Float.isFinite(data[i])) throw new IOException("Non-finite AA-1 key");
        }
        return data;
    }

    private static Vector3f vector(float[] data, int key, float fraction) {
        if (data.length == 3) return new Vector3f(data[0], data[1], data[2]);
        int i = key * 3;
        return new Vector3f(data[i], data[i+1], data[i+2])
                .lerp(new Vector3f(data[i+3], data[i+4], data[i+5]), fraction);
    }

    public static float frame(long tick, float partial) {
        return ((Math.floorMod(tick, PERIOD) + partial) * 1.2f) % FRAMES;
    }

    public Matrix4f pose(int rotor, float frame, Matrix4f out) {
        Track track = tracks[rotor];
        int key = (int) frame;
        float fraction = frame - key;
        float[] q = track.rotation;
        int i = q.length == 4 ? 0 : key * 4;
        var rotation = new Quaternionf(q[i], q[i+1], q[i+2], q[i+3]);
        if (q.length > 4) rotation.slerp(new Quaternionf(q[i+4], q[i+5], q[i+6], q[i+7]), fraction);
        return out.translationRotateScale(vector(track.translation, key, fraction), rotation.normalize(),
                vector(track.scale, key, fraction));
    }
}
