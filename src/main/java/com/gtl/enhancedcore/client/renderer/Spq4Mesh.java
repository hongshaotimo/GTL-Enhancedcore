package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.Spq4Presentation;
import com.gtl.enhancedcore.common.structure.PackedShm;
import java.io.ByteArrayInputStream;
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

/** Exact R1 four-group SHM1, using the project's existing worker/uploader and OpenGL vertex layout. */
final class Spq4Mesh {
    static final String NAME = "super_particle_collider_spq4";
    static final String ATLAS = "textures/formed/" + NAME + ".png";
    private static final String META = "formed_metadata/" + NAME;
    private static final String MODEL = "models/formed/" + NAME + ".bin.gz";
    private static final String MODEL_SHA = "2774b62c7ae9bcb3b7867a975ea950b5094b304cbe35297ac47c3308920fdaf0";
    private static final int[] VERTICES = {79412, 2052, 2052, 85974};
    private static final int[] TRIANGLES = {45840, 1152, 1152, 35840};
    private static final int FRAMES = 193;
    private final ShmMesh[] meshes = new ShmMesh[4];
    private final float[][] shifts = new float[2][FRAMES];
    private final Matrix4f matrix = new Matrix4f();
    final BlockPos[] cells, fringe;

    Spq4Mesh(MachineUpload<?> assets) throws IOException {
        byte[] binary = signed(assets, MODEL, 1505182, MODEL_SHA);
        var meta = JsonParser.parseString(new String(signed(assets, META + ".json", 11005,
                "a264f7fb89b59e85bcccb8a7cc7cd78d05cb0bed161e0e76064dbb816beaa058"),
                StandardCharsets.UTF_8)).getAsJsonObject();
        if (!"SP-Q4-R1".equals(meta.get("appearance_revision").getAsString())
                || !Spq4Presentation.ID.toString().equals(meta.get("machine").getAsString())
                || !MODEL_SHA.equals(meta.get("sha256").getAsString())) throw new IOException("Mismatched Q4 R1 inventory");
        try (var in = PackedShm.open(new ByteArrayInputStream(binary))) {
            if (in.readInt() != 0x53484d31 || in.readUnsignedShort() != 4
                    || in.readUnsignedShort() != 1 || in.readUnsignedShort() != 3)
                throw new IOException("Invalid Q4 SHM1 header");
            for (int i = 0; i < meshes.length; i++) {
                var m = meta.getAsJsonArray("meshes").get(i).getAsJsonObject();
                meshes[i] = ShmMesh.read(in, assets);
                if (m.get("vertices").getAsInt() != VERTICES[i] || meshes[i].indexCount() != TRIANGLES[i] * 3)
                    throw new IOException("Wrong Q4 attachment group index count");
            }
            for (int i = 1; i < meshes.length; i++) {
                int beam = i == 3 ? 1 : 0;
                if (in.readShort() != -1 || in.readShort() != i || in.readUnsignedByte() != beam
                        || in.readUnsignedByte() != beam || in.readUnsignedShort() != (beam == 1 ? 1 : FRAMES))
                    throw new IOException("Invalid R1 node or track");
                for (int t = 0; t < (beam == 1 ? 1 : FRAMES); t++) {
                    float x = in.readFloat();
                    if (!Float.isFinite(x) || Math.abs(x) > .96001f || in.readFloat() != 0f
                            || in.readFloat() != 0f || beam == 1 && x != 0f)
                        throw new IOException("R1 track outside reviewed axis and sweep");
                    if (beam == 0) shifts[i - 1][t] = x;
                }
                if (in.readUnsignedShort() != 1 || in.readFloat() != 0f || in.readFloat() != 0f
                        || in.readFloat() != 0f || in.readFloat() != 1f || in.readUnsignedShort() != 1
                        || in.readFloat() != 1f || in.readFloat() != 1f || in.readFloat() != 1f)
                    throw new IOException("Invalid Q4 rotation/scale");
            }
            if (in.read() != -1) throw new IOException("Trailing Q4 data");
        }
        var air = JsonParser.parseString(new String(signed(assets, META + ".clearance.json", 519666,
                "19581d9fd3cbd3582fb8c38d431912afa7d1201d2a30e523229dc116128d0343"),
                StandardCharsets.UTF_8)).getAsJsonObject();
        if (!MODEL_SHA.equals(air.get("mesh_sha").getAsString())) throw new IOException("Q4 clearance belongs to another mesh");
        var anchor = air.getAsJsonArray("anchor_pattern");
        if (anchor.size() != 3 || anchor.get(0).getAsInt() != Spq4Presentation.X
                || anchor.get(1).getAsInt() != Spq4Presentation.Y || anchor.get(2).getAsInt() != Spq4Presentation.Z)
            throw new IOException("Invalid Q4 clearance anchor");
        var coords = air.getAsJsonArray("all");
        if (coords.size() != 5213) throw new IOException("Invalid Q4 clearance count");
        cells = new BlockPos[coords.size()];
        var seen = new HashSet<BlockPos>();
        for (int i = 0; i < cells.length; i++) {
            var p = coords.get(i).getAsJsonArray();
            if (p.size() != 3) throw new IOException("Invalid Q4 clearance address");
            int x = p.get(0).getAsInt(), y = p.get(1).getAsInt(), z = p.get(2).getAsInt();
            var offset = new BlockPos(x - Spq4Presentation.X, y - Spq4Presentation.Y, z - Spq4Presentation.Z);
            if (x < 35 || x > 95 || y < 37 || y > 52 || z < 32 || z > 106 || !seen.add(offset))
                throw new IOException("Unreviewed Q4 clearance cell");
            cells[i] = offset;
        }
        // Build once on the existing loader worker, not while drawing a 5,213-cell sweep.
        var perimeter = new HashSet<BlockPos>();
        for (var p : cells) for (var b : BlockPos.betweenClosed(p.offset(-1,-1,-1), p.offset(1,1,1)))
            if (!seen.contains(b)) perimeter.add(b.immutable());
        fringe = perimeter.toArray(BlockPos[]::new);
    }

    void drawGroup(int group, int parts, float phase) {
        matrix.identity();
        if (group == 1 || group == 2) {
            float at = Math.min(Math.nextDown(FRAMES - 1f), Math.max(0f, phase * (FRAMES - 1)));
            int i = (int) at;
            float[] a = shifts[group - 1];
            matrix.translation(a[i] + (at - i) * (a[i + 1] - a[i]), 0f, 0f);
        }
        try (var stack = MemoryStack.stackPush()) {
            GL20.glUniformMatrix4fv(parts, false, matrix.get(stack.mallocFloat(16)));
        }
        meshes[group].draw();
    }

    private static byte[] signed(MachineUpload<?> assets, String path, int length, String digest) throws IOException {
        try (var in = assets.open(GTLEnhancedcore.id(path))) {
            byte[] contents = in.readNBytes(length + 1);
            if (contents.length == length && digest.equals(HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(contents)))) return contents;
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException(ex);
        }
        throw new IOException("Mismatched Q4 R1 file; keeping original block rendering: " + path);
    }
}
