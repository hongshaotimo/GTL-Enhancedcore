package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.PackedShm;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.structure.HarmonyMotion;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;

import static com.gtl.enhancedcore.GTLEnhancedcore.id;
import static com.gtl.enhancedcore.common.structure.HarmonyMotion.*;

final class HarmonyModel {
    private static final int TRIANGLES = 879_768;
    private final ShmMesh[] meshes = new ShmMesh[COUNT];
    private final Matrix4f[] poses = new Matrix4f[SPHERE];
    private final HarmonyMotion motion;
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final Matrix4f clip = new Matrix4f();
    private final Vector3f lo = new Vector3f(), hi = new Vector3f();
    final int[] textures;
    boolean submitted;

    HarmonyModel(MachineUpload<?> assets) throws IOException {
        textures = assets.textures;
        try (var reader = assets.getResourceOrThrow(id("formed_metadata/eye_of_harmony.timeline.json")).openAsReader()) {
            var meta = JsonParser.parseReader(reader).getAsJsonObject();
            if (!"EH-2".equals(meta.get("revision").getAsString()) || meta.get("samples").getAsInt() != 385
                    || meta.get("ticks").getAsInt() != PERIOD || meta.get("shader_ticks").getAsInt() != COSMOS
                    || meta.get("triangles").getAsInt() != TRIANGLES || meta.get("mesh_count").getAsInt() != COUNT || meta.get("fixed").getAsInt() != FIXED
                    || meta.get("dynamic_records").getAsInt() != COUNT - FIXED || meta.get("fps").getAsInt() != 24)
                throw new IOException("Unexpected EH-2 timeline");
        }
        try (var in = PackedShm.open(assets.open(id(PATH)))) {
            header(in);
            long indices = 0;
            for (int i = 0; i < COUNT; i++) {
                meshes[i] = ShmMesh.read(in, assets);
                if (i < FIXED) meshes[i].rigid();
                indices += meshes[i].indexCount();
                if (i < SPHERE) poses[i] = new Matrix4f();
            }
            if (indices != TRIANGLES * 3L || meshes[SPHERE].indexCount() != 20480 * 3)
                throw new IOException("Unexpected EH-2 geometry");
            motion = new HarmonyMotion(in);
        }
    }

    boolean hardware(int parts, Matrix4f view, Matrix4f projection, float frame) {
        submitted = false;
        frustum.set(clip.set(projection).mul(view));
        try (var stack = MemoryStack.stackPush()) {
            var matrix = stack.mallocFloat(16);
            boolean identity = false;
            for (int i = 0; i < SPHERE; i++) {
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
                motion.pose(i - FIXED, frame, poses[i]).transformAab(mesh.min(), mesh.max(), lo, hi);
                if (!frustum.testAab(lo, hi)) continue;
                GL20.glUniformMatrix4fv(parts, false, poses[i].get(matrix));
                draw(mesh);
            }
        }
        return frustum.testAab(meshes[SPHERE].min(), meshes[SPHERE].max());
    }

    void sphere() { draw(meshes[SPHERE]); }

    private void draw(ShmMesh mesh) {
        mesh.draw();
        submitted = true;
    }
}
