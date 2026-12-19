package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.PackedShm;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

/** Validated SHM1 with the two attachments' own track lengths, materials and rest poses. */
final class FactoryAttachmentMesh {
    static final String SMELTER = "alloy_blast_smelter", ASSEMBLY = "assembly_line_alk1",
            GAS = "large_gas_collector", DESULFURIZER = "desulfurizer_ds01", WOOD = "wood_distillation",
            CRACKER = "large_cracker_lr01";
    static final int GAS_SLOT = 1, DESULFURIZER_SLOT = 2, WOOD_SLOT = 17, CRACKER_SLOT = 18;
    private static final String MESH = "models/formed/", META = "formed_metadata/";
    private final ShmMesh[] meshes;
    private final Joint[] joints;
    private final boolean assembly, gas, wood;
    final BlockPos[] air;
    private final Vector3f translation = new Vector3f(), scale = new Vector3f();
    private final Quaternionf rotation = new Quaternionf(), next = new Quaternionf();
    private final Matrix4f pose = new Matrix4f();

    private record Joint(int mesh, boolean workOnly, float[] move, float[] spin, float[] size) {}

    FactoryAttachmentMesh(MachineUpload<?> assets, int inputs) throws IOException {
        boolean desulfurizer = inputs == DESULFURIZER_SLOT;
        boolean cracker = inputs == CRACKER_SLOT;
        gas = inputs == GAS_SLOT;
        wood = inputs == WOOD_SLOT;
        assembly = inputs >= 4 && inputs <= 16 || desulfurizer || cracker;
        String name = gas ? GAS : wood ? WOOD : desulfurizer ? DESULFURIZER : cracker ? CRACKER
                : assembly ? ASSEMBLY + "_i" + String.format(Locale.ROOT, "%02d", inputs) : SMELTER;
        var id = GTLEnhancedcore.id(MESH + name);
        int count, triangles, samples;
        if (cracker) {
            var index = json(assets, MESH + name + ".index.json");
            var timeline = json(assets, MESH + name + ".timeline.json");
            if (!"LR01-2".equals(index.get("schema").getAsString())
                    || !"gtceu:large_cracker".equals(index.get("target").getAsString())
                    || !id.toString().equals(index.get("mesh").getAsString())
                    || !"LR01-2".equals(timeline.get("schema").getAsString())
                    || !id.toString().equals(timeline.get("asset").getAsString())
                    || timeline.get("mesh_count").getAsInt() != 15 || timeline.get("node_count").getAsInt() != 14
                    || timeline.get("static_meshes").getAsInt() != 1 || timeline.get("unique_triangles").getAsInt() != 43_304
                    || timeline.getAsJsonObject("base").get("samples").getAsInt() != 121
                    || timeline.getAsJsonObject("base").get("period_ticks").getAsInt() != 100)
                throw new IOException("Invalid LR-01 r2 hardware");
            count = 15; triangles = 43_304; samples = 121;
            air = new BlockPos[0];
        } else if (wood) {
            var timeline = json(assets, META + name + ".timeline.json");
            var clock = timeline.getAsJsonObject("visual_clock");
            if (!"WDT-1".equals(timeline.get("schema").getAsString())
                    || !"gtceu:wood_distillation".equals(timeline.get("machine").getAsString())
                    || clock.get("samples_including_endpoint").getAsInt() != 145
                    || clock.get("period_ticks_full_load").getAsInt() != 110)
                throw new IOException("Invalid WDT-1 timeline");
            count = 5; triangles = 29_448; samples = 145;
            var clearance = json(assets, META + name + ".clearance.json");
            var origin = clearance.getAsJsonArray("anchor");
            var cells = clearance.getAsJsonArray("cells");
            if (origin.size() != 3 || origin.get(0).getAsInt() != 22 || origin.get(1).getAsInt() != 2
                    || origin.get(2).getAsInt() != 2 || cells.size() != 319)
                throw new IOException("Invalid WDT-1 clearance");
            air = new BlockPos[cells.size()];
            var seen = new java.util.HashSet<BlockPos>();
            for (int i = 0; i < air.length; i++) {
                var c = cells.get(i).getAsJsonArray();
                int x = c.get(0).getAsInt(), y = c.get(1).getAsInt(), z = c.get(2).getAsInt();
                air[i] = new BlockPos(x - 22, y - 2, z - 2);
                if (c.size() != 3 || x < 0 || x > 44 || y < 0 || y > 41 || z < 0 || z > 42
                        || !seen.add(air[i])) throw new IOException("Invalid WDT-1 clearance cell " + c);
            }
        } else if (desulfurizer) {
            var index = json(assets, MESH + name + ".index.json");
            var timeline = json(assets, MESH + name + ".timeline.json");
            if (!"gtceu:desulfurizer".equals(index.get("target").getAsString())
                    || !id.toString().equals(index.get("mesh").getAsString())
                    || !"DS01-1".equals(timeline.get("schema").getAsString())
                    || !id.toString().equals(timeline.get("asset").getAsString())
                    || timeline.get("mesh_count").getAsInt() != 15 || timeline.get("node_count").getAsInt() != 14
                    || timeline.get("static_meshes").getAsInt() != 1
                    || timeline.get("unique_triangles").getAsInt() != 68_560
                    || timeline.getAsJsonObject("base").get("samples").getAsInt() != 121
                    || timeline.getAsJsonObject("base").get("period_ticks").getAsInt() != 100)
                throw new IOException("Invalid DS-01 hardware");
            count = 15; triangles = 68_560; samples = 121;
            air = new BlockPos[0];
        } else if (assembly) {
            var index = json(assets, MESH + ASSEMBLY + ".index.json");
            var indexed = index.getAsJsonObject("by_original_ulv_input_count").get(Integer.toString(inputs));
            var timeline = json(assets, MESH + name + ".timeline.json");
            if (!id.toString().equals(indexed.getAsString()) || !"ALK1-1".equals(timeline.get("schema").getAsString())
                    || !id.toString().equals(timeline.get("asset").getAsString())
                    || timeline.get("input_buses").getAsInt() != inputs
                    || timeline.get("static_meshes").getAsInt() != 1
                    || timeline.getAsJsonObject("base").get("period_ticks").getAsInt() != 100)
                throw new IOException("Invalid AL-K1 variant " + id);
            count = timeline.get("mesh_count").getAsInt();
            triangles = timeline.get("unique_triangles").getAsInt();
            samples = timeline.getAsJsonObject("base").get("samples").getAsInt();
            if (count < 2 || count > 32 || triangles <= 0 || triangles > 200_000 || samples != 121
                    || timeline.get("node_count").getAsInt() != count - 1)
                throw new IOException("Invalid AL-K1 inventory " + id);
            air = new BlockPos[0];
        } else {
            var timeline = json(assets, META + name + ".timeline.json");
            int anchor = gas ? 6 : 5;
            if (gas) {
                if (!"LGC-V1".equals(timeline.get("schema").getAsString())
                        || timeline.getAsJsonObject("visual_clock").get("samples_including_endpoint").getAsInt() != 121)
                    throw new IOException("Invalid LGC-V1 timeline");
                count = 4; triangles = 26_728; samples = 121;
            } else {
                if (!"ABS-M1".equals(timeline.get("schema").getAsString())
                        || timeline.getAsJsonObject("base").get("samples").getAsInt() != 97)
                    throw new IOException("Invalid ABS-M1 timeline");
                count = 4; triangles = 16_112; samples = 97;
            }
            var clearance = json(assets, META + name + ".clearance.json");
            var origin = clearance.getAsJsonArray("anchor");
            var cells = clearance.getAsJsonArray(gas ? "block_cells" : "cells");
            if (origin.size() != 3 || origin.get(0).getAsInt() != anchor || origin.get(1).getAsInt() != 1
                    || origin.get(2).getAsInt() != 0 || cells.size() != (gas ? 91 : 38))
                throw new IOException("Invalid attachment clearance " + name);
            air = new BlockPos[cells.size()];
            var unique = new java.util.HashSet<BlockPos>();
            for (int i = 0; i < air.length; i++) {
                var c = cells.get(i).getAsJsonArray();
                int x = c.get(0).getAsInt(), y = c.get(1).getAsInt(), z = c.get(2).getAsInt();
                air[i] = new BlockPos(x - anchor, y - 1, z);
                if (c.size() != 3 || x < 0 || x > (gas ? 12 : 10) || y < 0 || y > (gas ? 9 : 7)
                        || z < 0 || z > (gas ? 7 : 6) || !unique.add(air[i]))
                    throw new IOException("Invalid attachment clearance cell " + c);
            }
        }
        meshes = new ShmMesh[count];
        joints = new Joint[count - 1];
        try (var in = PackedShm.open(assets.open(GTLEnhancedcore.id(MESH + name + ".bin.gz")))) {
            if (in.readInt() != 0x53484d31 || in.readUnsignedShort() != count
                    || in.readUnsignedShort() != 1 || in.readUnsignedShort() != joints.length)
                throw new IOException("Invalid SHM1 header " + id);
            int total = 0;
            for (int i = 0; i < meshes.length; i++) {
                var mesh = meshes[i] = ShmMesh.read(in, assets);
                total += mesh.indexCount() / 3;
                if (total > triangles) throw new IOException("Unexpected triangle count " + id);
            }
            for (int i = 0; i < joints.length; i++) {
                int root = in.readShort(), mesh = in.readShort();
                int mode = in.readUnsignedByte(), tag = in.readUnsignedByte();
                if (root != -1 || mesh != i + 1 || (mode & ~1) != 0
                        || (assembly ? tag != 0 : wood ? mode != (i == 2 ? 1 : 0)
                                || tag != (i >= 2 ? 1 : 0) : mode != (i == 2 ? 1 : 0) || tag != mode))
                    throw new IOException("Invalid SHM1 node " + id + " #" + i);
                joints[i] = new Joint(mesh, mode == 1, keys(in, 3, samples), keys(in, 4, samples),
                        keys(in, 3, samples));
            }
            if (total != triangles || in.read() != -1) throw new IOException("Invalid SHM1 inventory " + id);
        }
    }

    private static JsonObject json(ResourceProvider assets, String path) throws IOException {
        try (var reader = new InputStreamReader(assets.open(GTLEnhancedcore.id(path)), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static float[] keys(DataInputStream in, int components, int expected) throws IOException {
        int n = in.readUnsignedShort();
        if (n != 1 && n != expected) throw new IOException("Invalid attachment track");
        float[] values = new float[n * components];
        for (int i = 0; i < values.length; i++) {
            values[i] = in.readFloat();
            if (!Float.isFinite(values[i])) throw new IOException("Invalid attachment key");
        }
        return values;
    }

    void draw(ShaderInstance shader, int matrixUniform, float frame, float gain, boolean workOnly) {
        submit(shader, matrixUniform, meshes[0], pose.identity());
        for (var joint : joints) {
            if (joint.workOnly && (!workOnly || gas) || wood && joint.mesh == 4) continue;
            vector(joint.move, frame, translation);
            vector(joint.size, frame, scale);
            quaternion(joint.spin, frame);
            if (!assembly && !gas && !wood) {
                if (joint.mesh == 1) translation.y = .092f + (translation.y - .092f) * gain;
                if (joint.mesh == 2) rotation.set(next.rotationZ(.8552113335f).slerp(rotation, gain));
            }
            if (Math.min(scale.x, Math.min(scale.y, scale.z)) < .0001f) continue;
            submit(shader, matrixUniform, meshes[joint.mesh], pose.translationRotateScale(translation, rotation, scale));
        }
    }

    void bindOverlay(ShaderInstance shader) {
        shader.safeGetUniform("Part").set(pose.identity());
        shader.apply();
    }
    void drawOverlay() { meshes[wood ? 4 : 3].draw(); }

    private static int first(float frame, int n) { return Math.min((int) frame, n - 1); }
    private static Vector3f vector(float[] keys, float frame, Vector3f dest) {
        int n = keys.length / 3;
        int i = first(frame, n) * 3, j = Math.min(i + 3, keys.length - 3);
        float k = frame - (int) frame;
        return dest.set(keys[i] + (keys[j] - keys[i]) * k,
                keys[i + 1] + (keys[j + 1] - keys[i + 1]) * k, keys[i + 2] + (keys[j + 2] - keys[i + 2]) * k);
    }

    private void quaternion(float[] keys, float frame) {
        int i = first(frame, keys.length / 4) * 4, j = Math.min(i + 4, keys.length - 4);
        rotation.set(keys[i], keys[i + 1], keys[i + 2], keys[i + 3]);
        if (j != i) rotation.slerp(next.set(keys[j], keys[j + 1], keys[j + 2], keys[j + 3]), frame - (int) frame);
    }

    private void submit(ShaderInstance shader, int matrixUniform, ShmMesh mesh, Matrix4f matrix) {
        if (assembly) {
            try (var stack = MemoryStack.stackPush()) {
                GL20.glUniformMatrix4fv(matrixUniform, false, matrix.get(stack.mallocFloat(16)));
                mesh.draw(1);
            }
        } else {
            shader.safeGetUniform("Part").set(matrix);
            shader.apply();
            mesh.draw();
        }
    }
}
