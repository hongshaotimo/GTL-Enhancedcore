package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonArray;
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

/** Read the reviewed, immutable mesh and sweep assets into the existing bounded uploader. */
final class FourthBatchMeshes {
    static final String ALLOY = "mega_alloy_blast_smelter";
    static final String BLAST = "mega_blast_furnace";
    static final String NEUTRON = "neutron_control_factory_sq1";
    private static final String PATH = "models/formed/";
    private static final String META = "formed_metadata/";
    private static final int[] ANGLE = {0, 1, -2, -1, 2, 2, -2};
    private FourthBatchMeshes() {}

    interface Model { BlockPos[] air(); }

    record Alloy(ShmMesh[] mesh, BlockPos[] air) implements Model {}
    record Blast(OrbitalModel mesh, BlockPos[] air) implements Model {}
    record Neutron(ShmMesh[] mesh, BlockPos[] air) implements Model {
        void draw(int parts, float phase, boolean work) {
            var pose = new Matrix4f();
            try (var stack = MemoryStack.stackPush()) {
                var buf = stack.mallocFloat(16);
                for (int i = 0; i < mesh.length; i++) {
                    if (i >= 5 && !work) continue;
                    pose.identity();
                    if (i != 0) pose.translation(0, 9.5f, 10).rotateZ((float) (Math.PI * 2 * phase * ANGLE[i]));
                    GL20.glUniformMatrix4fv(parts, false, pose.get(buf));
                    mesh[i].draw(1);
                }
            }
        }
    }

    static Alloy alloy(MachineUpload<?> upload) throws IOException {
        byte[] gzip = signed(upload, PATH + ALLOY + ".bin.gz", 306468,
                "a5aaed29a2cdf824e407794f42c410b946deeb83768363b7a21d34ddc671db2d");
        var air = JsonParser.parseString(new String(signed(upload, META + ALLOY + ".cells.json", 1214,
                "827ffd1eb4463726986546da8da8fddd71c342e954afc20d27c9e4ff1a393cf3"),
                StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("stages").get(0).getAsJsonArray();
        try (var in = PackedShm.open(new ByteArrayInputStream(gzip))) {
            var mesh = meshes(upload, in, 2, 2, 0, 26432);
            if (in.read() != -1) throw new IOException("MABS-01 trailing bytes");
            return new Alloy(mesh, cells(air, 100, -11, 11, -2, 16, -19, 3));
        }
    }

    static Blast blast(MachineUpload<?> upload) throws IOException {
        signed(upload, PATH + BLAST + ".bin.gz", 106320,
                "d8cf641172e719cb7efbb81492bec24c8d44412af0f1ce76c831f1f5336810b2");
        var air = JsonParser.parseString(new String(signed(upload, META + BLAST + ".clearance.json", 12082,
                "ab872190f50db6b035640dc1f8c003467c1c314c27b40228b65ecb9dc6862110"),
                StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("cells");
        var model = new OrbitalModel(upload, GTLEnhancedcore.id(BLAST), new OrbitalModel.Inventory(6, 1, 5, 8464));
        return new Blast(model, cells(air, 252, -21, 21, -2, 31, -1, 37));
    }

    static Neutron neutron(MachineUpload<?> upload) throws IOException {
        byte[] gzip = signed(upload, PATH + NEUTRON + ".bin.gz", 556098,
                "194beacd5d0c304fb3189c11b6f0d01a97b70b92a5f05281754e77235f7b727c");
        var air = JsonParser.parseString(new String(signed(upload, PATH + NEUTRON + ".clearance.json", 3274,
                "72d0e12fe3ffc4245eeef70b319e57a770701252a9717ddb08f321c7c42e3fa2"),
                StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("cells");
        try (var in = PackedShm.open(new ByteArrayInputStream(gzip))) {
            var mesh = meshes(upload, in, 7, 1, 6, 39416);
            // This reviewed asset bakes the same analytic Z rotations into 121 quaternion keys.
            // Check the exact pivot, scale and angles before using the continuous analytic form.
            for (int k = 1; k < mesh.length; k++) {
                int work = k >= 5 ? 1 : 0;
                if (in.readShort() != -1 || in.readShort() != k || in.readUnsignedByte() != work
                        || in.readUnsignedByte() != work || in.readUnsignedShort() != 1
                        || in.readFloat() != 0f || in.readFloat() != 9.5f || in.readFloat() != 10f
                        || in.readUnsignedShort() != 121)
                    throw new IOException("NCF-SQ1.1 joint or pivot mismatch at " + k);
                for (int t = 0; t <= 120; t++) {
                    double half = ANGLE[k] * Math.PI * t / 120.0;
                    if (!near(in.readFloat(), 0) || !near(in.readFloat(), 0)
                            || !near(in.readFloat(), Math.sin(half)) || !near(in.readFloat(), Math.cos(half)))
                        throw new IOException("NCF-SQ1.1 quaternion mismatch");
                }
                if (in.readUnsignedShort() != 1 || in.readFloat() != 1 || in.readFloat() != 1 || in.readFloat() != 1)
                    throw new IOException("NCF-SQ1.1 scale mismatch");
            }
            if (in.read() != -1) throw new IOException("NCF-SQ1.1 trailing bytes");
            return new Neutron(mesh, cells(air, 340, -11, 11, -1, 21, 0, 20));
        }
    }

    private static boolean near(float read, double expect) { return Math.abs(read - expect) <= .00000011; }

    private static ShmMesh[] meshes(MachineUpload<?> assets, DataInputStream in,
                                    int count, int fixed, int nodes, int triangles) throws IOException {
        if (in.readInt() != 0x53484d31 || in.readUnsignedShort() != count
                || in.readUnsignedShort() != fixed || in.readUnsignedShort() != nodes)
            throw new IOException("Invalid fourth batch SHM inventory");
        var meshes = new ShmMesh[count];
        int found = 0;
        for (int i = 0; i < count; i++) {
            assets.check();
            meshes[i] = ShmMesh.read(in, assets);
            found += meshes[i].indexCount() / 3;
        }
        if (found != triangles) throw new IOException("Unexpected fourth batch triangle count");
        return meshes;
    }

    private static BlockPos[] cells(JsonArray data, int count, int x0, int x1, int y0, int y1, int z0, int z1)
            throws IOException {
        if (data.size() != count) throw new IOException("Unexpected model clearance inventory");
        var all = new BlockPos[count];
        var seen = new HashSet<BlockPos>();
        for (int i = 0; i < count; i++) {
            var cell = data.get(i).getAsJsonArray();
            if (cell.size() != 3) throw new IOException("Invalid model clearance cell");
            int x = cell.get(0).getAsInt(), y = cell.get(1).getAsInt(), z = cell.get(2).getAsInt();
            var p = new BlockPos(x, y, z);
            if (x < x0 || x > x1 || y < y0 || y > y1 || z < z0 || z > z1 || !seen.add(p))
                throw new IOException("Model clearance outside its reviewed envelope");
            all[i] = p;
        }
        return all;
    }

    private static byte[] signed(MachineUpload<?> assets, String path, int length, String digest) throws IOException {
        try (var in = assets.open(GTLEnhancedcore.id(path))) {
            byte[] data = in.readNBytes(length + 1);
            if (data.length == length && digest.equals(HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(data)))) return data;
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        throw new IOException("Unexpected fourth batch asset; retained native blocks: " + path);
    }
}
