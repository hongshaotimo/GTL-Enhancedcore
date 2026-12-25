package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.PackedShm;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL14;
import com.gtl.enhancedcore.common.structure.AstrographMotion;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;

import static com.gtl.enhancedcore.GTLEnhancedcore.id;
import static com.gtl.enhancedcore.common.structure.AstrographMotion.*;

final class AstrographModel {
    private final ShmMesh[] meshes = new ShmMesh[COUNT];
    private final Matrix4f[] poses = new Matrix4f[OPTICS];
    private final AstrographMotion motion;
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final Matrix4f clip = new Matrix4f();
    private final Vector3f lo = new Vector3f(), hi = new Vector3f();
    private enum Layer { SOLID, ALPHA, ADD }
    private final Layer[] layers = new Layer[COUNT];
    private final boolean[] detailed = new boolean[256];
    private final int[] sorted = new int[COUNT];
    private final float[] depth = new float[COUNT];
    final int[] textures;
    boolean submitted;

    AstrographModel(MachineUpload<?> assets) throws IOException {
        textures = assets.textures;
        int[] expected = new int[COUNT];
        try (var reader = assets.getResourceOrThrow(id("formed_metadata/arcanic_astrograph.timeline.json")).openAsReader();
             var optical = assets.getResourceOrThrow(id("formed_metadata/arcanic_astrograph.optics.json")).openAsReader();
             var controls = assets.getResourceOrThrow(id("formed_metadata/arcanic_astrograph.controls.json")).openAsReader()) {
            var meta = JsonParser.parseReader(reader).getAsJsonObject();
            if (!"AA-1".equals(meta.get("revision").getAsString()) || meta.get("samples").getAsInt() != 577
                    || meta.get("ticks").getAsInt() != PERIOD || meta.get("shader_ticks").getAsInt() != COSMOS
                    || meta.get("triangles").getAsInt() != 872924 || meta.get("mesh_count").getAsInt() != COUNT || meta.get("fixed").getAsInt() != FIXED
                    || meta.get("dynamic_records").getAsInt() != COUNT - FIXED || meta.get("fps").getAsInt() != 24)
                throw new IOException("Unexpected AA-1 timeline");
            var optics = JsonParser.parseReader(optical).getAsJsonObject();
            for (var tag : JsonParser.parseReader(controls).getAsJsonObject().getAsJsonArray("reduced_skip_tags"))
                detailed[tag.getAsInt()] = true;
            var nodes = meta.getAsJsonArray("nodes");
            for (int i = OPTICS; i < COUNT; i++) {
                var node = nodes.get(i).getAsJsonObject();
                var properties = optics.getAsJsonObject(node.get("name").getAsString());
                expected[i] = properties.get("tag").getAsInt();
                if (expected[i] != node.get("tag").getAsInt()) throw new IOException("AA-1 tag " + i);
                layers[i] = switch (properties.get("layer").getAsString()) {
                    case "solid" -> Layer.SOLID;
                    case "alpha" -> Layer.ALPHA;
                    case "add" -> Layer.ADD;
                    default -> throw new IOException("AA-1 layer " + i);
                };
            }
        }
        try (var in = PackedShm.open(assets.open(id(PATH)))) {
            header(in);
            long indices = 0;
            for (int i = 0; i < COUNT; i++) {
                meshes[i] = ShmMesh.read(in, assets);
                if (i < FIXED) meshes[i].rigid();
                indices += meshes[i].indexCount();
                if (i < OPTICS) poses[i] = new Matrix4f();
                if (i == OPTICS - 1 && indices != 659744 * 3L) throw new IOException("AA-1 hardware geometry");
            }
            if (indices != 872924L * 3)
                throw new IOException("Unexpected AA-1 geometry");
            motion = new AstrographMotion(in);
            for (int i = OPTICS; i < COUNT; i++)
                if (motion.tags[i] != expected[i]) throw new IOException("Unexpected AA-1 optical tag " + i);
        }
    }

    void hardware(int parts, Matrix4f view, Matrix4f projection, float frame) {
        submitted = false;
        frustum.set(clip.set(projection).mul(view));
        try (var stack = MemoryStack.stackPush()) {
            var matrix = stack.mallocFloat(16);
            boolean identity = false;
            for (int i = 0; i < OPTICS; i++) {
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
    }

    void optics(Matrix4f view, int quality) {
        int count = 0, end = COUNT;
        for (int i = OPTICS; i < COUNT; i++) {
            int tag = motion.tags[i];
            if (quality == 1 && detailed[tag]) continue;
            var mesh = meshes[i];
            var a = mesh.min();
            var b = mesh.max();
            // The star clouds rotate in the vertex shader; only the outer shell bounds contain their full sweep.
            if (tag != 53 && tag != 54 && !frustum.testAab(a, b)) continue;
            switch (layers[i]) {
                case SOLID -> draw(mesh);
                case ADD -> sorted[--end] = i;
                case ALPHA -> {
                    // In eye space further objects have more negative z. Factors of 1/2 and translation cancel.
                    float z = (a.x()+b.x()) * view.m02() + (a.y()+b.y()) * view.m12() + (a.z()+b.z()) * view.m22();
                    depth[i] = z;
                    int slot = count++;
                    while (slot > 0 && depth[sorted[slot-1]] > z) {
                        sorted[slot] = sorted[slot-1];
                        slot--;
                    }
                    sorted[slot] = i;
                }
            }
        }
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        GL14.glBlendEquation(GL14.GL_FUNC_ADD);
        RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        for (int i = 0; i < count; i++) draw(meshes[sorted[i]]);
        RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
        for (int i = COUNT - 1; i >= end; i--) draw(meshes[sorted[i]]);
    }

    private void draw(ShmMesh mesh) {
        mesh.draw();
        submitted = true;
    }
}
