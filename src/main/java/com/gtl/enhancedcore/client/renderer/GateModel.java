package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.PackedShm;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.structure.GateRig;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;

import static com.gtl.enhancedcore.GTLEnhancedcore.id;
import static com.gtl.enhancedcore.common.structure.GateRig.*;

final class GateModel {
    private final ShmMesh[] meshes = new ShmMesh[COUNT];
    private final Matrix4f[] poses = new Matrix4f[PASSAGE];
    private final GateRig motion;
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final Matrix4f clip = new Matrix4f();
    private final Vector3f lo = new Vector3f(), hi = new Vector3f();
    final int[] textures;
    boolean submitted;

    GateModel(MachineUpload<?> assets) throws IOException {
        textures = assets.textures;
        try (var reader = assets.getResourceOrThrow(id("formed_metadata/door_of_create.timeline.json")).openAsReader()) {
            var meta = JsonParser.parseReader(reader).getAsJsonObject();
            if (!"DC-1".equals(meta.get("revision").getAsString()) || meta.get("samples").getAsInt() != 385
                    || meta.get("ticks").getAsInt() != 320 || meta.get("shader_ticks").getAsInt() != 640
                    || meta.get("triangles").getAsInt() != 596822 || meta.get("mesh_count").getAsInt() != COUNT || meta.get("fixed").getAsInt() != FIXED
                    || meta.get("dynamic_records").getAsInt() != COUNT - FIXED || meta.get("fps").getAsInt() != 24)
                throw new IOException("Unexpected DC-1 timeline");
        }
        try (var in = PackedShm.open(assets.open(id("models/formed/door_of_create.bin.gz")))) {
            header(in);
            long indices = 0;
            for (int i = 0; i < COUNT; i++) {
                meshes[i] = ShmMesh.read(in, assets);
                if (i < FIXED) meshes[i].rigid();
                indices += meshes[i].indexCount();
                if (i < PASSAGE) poses[i] = new Matrix4f();
            }
            if (indices != 596822L * 3 || meshes[PASSAGE].indexCount() != 154 * 3)
                throw new IOException("Unexpected DC-1 geometry");
            motion = GateRig.get();
            if (motion == null) throw new IOException("DC-1 shared rig unavailable");
        }
    }

    boolean hardware(int parts, Matrix4f view, Matrix4f projection, float seconds, float drive) {
        submitted = false;
        frustum.set(clip.set(projection).mul(view));
        try (var stack = MemoryStack.stackPush()) {
            var matrix = stack.mallocFloat(16);
            boolean identity = false;
            for (int i = 0; i < PASSAGE; i++) {
                var mesh = meshes[i];
                if (i < FIXED) {
                    if (!frustum.testAab(mesh.min(), mesh.max())) continue;
                    if (!identity) {
                        GL20.glUniformMatrix4fv(parts, false, poses[i].get(matrix));
                        identity = true;
                    }
                    submitted |= mesh.drawFixed(frustum, view, projection);
                    continue;
                }
                motion.pose(i, seconds, drive, poses[i]).transformAab(mesh.min(), mesh.max(), lo, hi);
                if (!frustum.testAab(lo, hi)) continue;
                GL20.glUniformMatrix4fv(parts, false, poses[i].get(matrix));
                draw(mesh);
            }
        }
        return frustum.testAab(meshes[PASSAGE].min(), meshes[PASSAGE].max());
    }

    void passage() { draw(meshes[PASSAGE]); }

    private void draw(ShmMesh mesh) {
        mesh.draw();
        submitted = true;
    }
}
