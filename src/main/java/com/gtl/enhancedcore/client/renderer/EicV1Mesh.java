
package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.PackedShm;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

/** The checked five-group SHM1, with the same bytes after the release build's SHP1 transport. */
final class EicV1Mesh {
    static final String NAME = "electric_implosion_compressor_eicv1";
    // The legacy clearance file is authored in the original 5/1/0 coordinate frame.
    // EicV1Structure now describes the replacement EIC-2 layout.
    private static final int ANCHOR_X = 5, ANCHOR_Y = 1, ANCHOR_Z = 0;
    private static final String PREFIX = "formed_metadata/" + NAME;
    private static final String AUTHORING_SHA = "b960e4ea799d4046891bd115dc2449e74df5e3bbad5b264ac7d34cea1d37479d";
    private static final int[] TRIANGLES = {6320, 1008, 1008, 576, 836};
    private static final int FRAMES = 145;
    static final float CHARGE_FROM = .075f, CHARGE_TO = .963f, FIELD_FROM = .498f, FIELD_TO = .736f;
    final BlockPos[] air;
    private final ShmMesh[] meshes = new ShmMesh[5];
    private final float[][] travel = new float[2][FRAMES];
    private final float[][] charge = new float[4][FRAMES];
    private final Matrix4f pose = new Matrix4f();

    EicV1Mesh(MachineUpload<?> upload) throws IOException {
        final byte[] payload;
        try (var packed = PackedShm.open(upload.open(GTLEnhancedcore.id("models/formed/" + NAME + ".bin.gz")))) {
            // Validate the decoded bytes, never the gzip/SHP1 encoding chosen by Gradle.
            payload = checked(packed.readNBytes(607491), 607490,
                    "388db91a2d56009b4bd555fd61f956182a545de5581c46cc1c30489aaa5988b7", "SHM1");
        }
        try (var in = new DataInputStream(new ByteArrayInputStream(payload))) {
            if (in.readInt() != 0x53484d31 || in.readUnsignedShort() != 5
                    || in.readUnsignedShort() != 1 || in.readUnsignedShort() != 4)
                throw new IOException("Invalid EIC-V1 SHM inventory");
            for (int i = 0; i < meshes.length; i++) {
                meshes[i] = ShmMesh.read(in, upload);
                if (meshes[i].indexCount() != TRIANGLES[i] * 3) throw new IOException("Incorrect EIC-V1 group " + i);
            }
            for (int group = 1; group < 5; group++) {
                int window = group >= 3 ? 1 : 0;
                if (in.readShort() != -1 || in.readShort() != group || in.readUnsignedByte() != window
                        || in.readUnsignedByte() != (group == 4 ? 1 : 0)
                        || in.readUnsignedShort() != (group == 4 ? 1 : FRAMES))
                    throw new IOException("Invalid EIC-V1 motion header");
                for (int t = 0; t < (group == 4 ? 1 : FRAMES); t++) {
                    float x = in.readFloat(), y = in.readFloat(), z = in.readFloat();
                    if (group <= 2) travel[group - 1][t] = x;
                    if (group == 3) { charge[0][t] = x; charge[1][t] = y; charge[2][t] = z; }
                }
                if (in.readUnsignedShort() != 1 || in.readFloat() != 0 || in.readFloat() != 0
                        || in.readFloat() != 0 || in.readFloat() != 1
                        || in.readUnsignedShort() != (group == 3 ? FRAMES : 1))
                    throw new IOException("Invalid EIC-V1 rotation or scale format");
                for (int t = 0; t < (group == 3 ? FRAMES : 1); t++) {
                    float sx = in.readFloat();
                    if (in.readFloat() != 1 || in.readFloat() != 1 || group != 3 && sx != 1)
                        throw new IOException("Invalid EIC-V1 scale");
                    if (group == 3) charge[3][t] = sx;
                }
            }
            if (in.read() != -1) throw new IOException("Trailing EIC-V1 motion bytes");
        }

        try (var in = upload.open(GTLEnhancedcore.id(PREFIX + ".clearance.json"))) {
            var json = JsonParser.parseString(new String(checked(in.readNBytes(10206), 10205,
                    "33f5c3b7521eee6662ca441490857f49f395936c030ad54f3f40d07d74da049d",
                    "air envelope"), StandardCharsets.UTF_8)).getAsJsonObject();
            if (!AUTHORING_SHA.equals(json.get("geometry_sha").getAsString())) throw new IOException("EIC-V1 envelope mismatch");
            var a = json.getAsJsonArray("anchor_authoring");
            if (a.get(0).getAsInt() != ANCHOR_X || a.get(1).getAsInt() != ANCHOR_Y
                    || a.get(2).getAsInt() != ANCHOR_Z)
                throw new IOException("Incorrect EIC-V1 anchor");
            var cells = json.getAsJsonArray("safe_air_cells_authoring_xyz");
            if (cells.size() != 18) throw new IOException("Incorrect EIC-V1 swept-cell inventory");
            air = new BlockPos[cells.size()];
            var seen = new HashSet<BlockPos>();
            for (int i = 0; i < air.length; i++) {
                var cell = cells.get(i).getAsJsonArray();
                int x = cell.get(0).getAsInt(), y = cell.get(1).getAsInt(), z = cell.get(2).getAsInt();
                if (x < 2 || x > 8 || y < 2 || y > 4 || z < 1 || z > 5
                        || !seen.add(air[i] = new BlockPos(x - ANCHOR_X, y - ANCHOR_Y, z - ANCHOR_Z)))
                    throw new IOException("Incorrect EIC-V1 chamber cell");
            }
        }
    }

    void draw(int group, int parts, float phase) {
        pose.identity();
        if (group >= 1 && group <= 3) {
            float sample = Math.max(0f, Math.min(1f, phase)) * (FRAMES - 1);
            int lo = Math.min((int) sample, FRAMES - 2);
            float t = sample - lo;
            if (group <= 2) {
                pose.translation(interpolate(travel[group - 1], lo, t), 0f, 0f);
            } else {
                pose.translation(interpolate(charge[0], lo, t), interpolate(charge[1], lo, t),
                        interpolate(charge[2], lo, t)).scale(interpolate(charge[3], lo, t), 1f, 1f);
            }
        }
        try (var stack = MemoryStack.stackPush()) {
            GL20.glUniformMatrix4fv(parts, false, pose.get(stack.mallocFloat(16)));
        }
        meshes[group].draw();
    }

    private static float interpolate(float[] values, int n, float t) {
        return values[n] + (values[n + 1] - values[n]) * t;
    }

    private static byte[] checked(byte[] contents, int bytes, String expected, String name) throws IOException {
        try {
            if (contents.length == bytes && expected.equals(HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(contents)))) return contents;
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException(ex);
        }
        throw new IOException("Unreviewed EIC-V1 " + name + "; retaining the real block structure");
    }
}
