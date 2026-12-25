package com.gtl.enhancedcore.client.renderer.machine;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.machine.UhvMachineRenderer.Axes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Solid bodies and glass each enter the caller's normal entity batch once. */
final class UhvModelDraw {
    private static final RenderType METAL = RenderType.entityCutoutNoCull(GTLEnhancedcore.id("textures/machine/uhv_a_grain.png"));
    private static final RenderType GLASS = RenderType.entityTranslucent(GTLEnhancedcore.id("textures/machine/uhv_a_grain.png"));

    private UhvModelDraw() {}

    static void draw(UhvModel model, Axes axes, PoseStack stack, MultiBufferSource source,
                     BlockEntity owner, int light, int overlay, Vec3 camera, int mode, Integer tint, int quality,
                     double seconds, boolean moving) {
        var sample = owner == null ? null : UhvClearance.of(owner, model, axes);
        var x = axes.x();
        var y = axes.y();
        var z = axes.z();
        var basis = new Matrix4f()
                .m00(x.getX()).m01(x.getY()).m02(x.getZ())
                .m10(y.getX()).m11(y.getY()).m12(y.getZ())
                .m20(z.getX()).m21(z.getY()).m22(z.getZ());
        var base = new Matrix4f(stack.last().pose()).translate(.5f,.5f,.5f).mul(basis);
        var normal = new Matrix3f(stack.last().normal()).mul(new Matrix3f(basis));
        var delta = new Matrix4f();
        var transform = new Matrix4f();
        var direction = new Matrix3f();
        var inverse = new Matrix3f();
        float[] frame = new float[12];
        var up = owner == null ? null : stack.last().pose().transformDirection(0, 1, 0, new Vector3f()).normalize();
        for (int pass = 0; pass < 2; pass++) {
            VertexConsumer out = null;
            for (var part : model.parts()) {
                boolean running = mode >= 0 && (part.mode() == 0 || part.mode() == mode);
                if (part.state() == (running ? 1 : 2)) continue;
                int lod = level(camera, part.box(), quality);
                var faces = part.lod()[lod];
                if (faces == null || faces.count() == 0 || pass == 1 && !faces.translucent()) continue;
                if (sample != null && !sample.mounted(owner, part.mounts())) continue;
                if (!transform(part, delta, part.state() == 0 ? moving : running, seconds, frame)) continue;
                int packed = sample == null || camera == null ? light : sample.light(owner, part.cells(), light);
                if (packed < 0) continue;
                boolean reverse = axes.reverse();
                if (part.track() != null) {
                    float determinant = delta.determinant3x3();
                    if (Math.abs(determinant) < .0000001f) continue;
                    transform.set(base).mul(delta);
                    direction.set(normal).mul(inverse.set(delta).invert().transpose());
                    reverse ^= determinant < 0;
                } else {
                    transform.set(base);
                    direction.set(normal);
                }
                if (out == null) out = source.getBuffer(pass == 0 ? METAL : GLASS);
                float pulse = running ? .88f + .12f * (float) Math.cos(seconds * 3.8 + part.phase() * .02454) : 1;
                emit(out, faces, transform, direction, reverse, packed, overlay, pass, running, pulse, tint, up);
            }
        }
    }

    private static int level(Vec3 camera, AABB box, int quality) {
        if (camera == null) return 1;
        double dx = Math.max(0, Math.max(box.minX - camera.x, camera.x - box.maxX));
        double dy = Math.max(0, Math.max(box.minY - camera.y, camera.y - box.maxY));
        double dz = Math.max(0, Math.max(box.minZ - camera.z, camera.z - box.maxZ));
        double distance = dx*dx + dy*dy + dz*dz;
        if (quality >= 2 && distance < (quality == 3 ? 400 : 144)) return 0;
        return distance < (quality >= 2 ? 1600 : 400) ? 1 : 2;
    }

    private static boolean transform(UhvModel.Part part, Matrix4f result, boolean active, double seconds,
                                     float[] values) {
        result.identity();
        var track = part.track();
        if (track != null) {
            var data = track.frames();
            double at = active ? seconds * track.fps() % (data.length / 12) : 0;
            int first = (int) at * 12, next = (first + 12) % data.length;
            if (hidden(data, first)) return false;
            // Discrete visibility changes must not interpolate a disappearing part through the controller.
            float blend = hidden(data, next) ? 0f : (float)(at - (int)at);
            for (int i = 0; i < 12; i++) values[i] = data[first+i] + (data[next+i] - data[first+i]) * blend;
            result.m00(values[0]).m10(values[1]).m20(values[2]).m30(values[3])
                    .m01(values[4]).m11(values[5]).m21(values[6]).m31(values[7])
                    .m02(values[8]).m12(values[9]).m22(values[10]).m32(values[11]);
        }
        return true;
    }

    private static boolean hidden(float[] data, int i) {
        for (int j = 0; j < 12; j++) if (data[i+j] != 0) return false;
        return true;
    }

    private static void emit(VertexConsumer out, UhvModel.Faces faces, Matrix4f matrix, Matrix3f normals,
                             boolean reverse, int light, int overlay, int pass, boolean active, float pulse, Integer tint, Vector3f up) {
        var paint = faces.paint();
        var v = faces.data();
        for (int i = 0, start = 0; i < paint.length; i += 3, start += 15) {
            int rgba = paint[i + (active ? 1 : 0)], alpha = rgba & 255;
            if ((alpha < 255) != (pass == 1)) continue;
            int flags = paint[i+2];
            boolean glow = (flags & (active ? 2 : 1)) != 0;
            int red = rgba >>> 24, green = rgba >>> 16 & 255, blue = rgba >>> 8 & 255;
            if ((flags & 4) != 0 && tint != null) {
                red = (red + 3 * (tint >>> 16 & 255)) >> 2;
                green = (green + 3 * (tint >>> 8 & 255)) >> 2;
                blue = (blue + 3 * (tint & 255)) >> 2;
            }
            if (glow && active) {
                red = Math.round(red * pulse);
                green = Math.round(green * pulse);
                blue = Math.round(blue * pulse);
            }
            int packed = glow ? LightTexture.FULL_BRIGHT : light;
            float a = v[start], b = v[start+1], c = v[start+2];
            float nx = normals.m00()*a + normals.m10()*b + normals.m20()*c;
            float ny = normals.m01()*a + normals.m11()*b + normals.m21()*c;
            float nz = normals.m02()*a + normals.m12()*b + normals.m22()*c;
            float length = (float) Math.sqrt(nx*nx + ny*ny + nz*nz);
            if (length < .00001f) continue;
            nx /= length;
            ny /= length;
            nz /= length;
            if (up != null && !glow && pass == 0 && (flags & 4) == 0) {
                // UHM uses native entity buffers. Keep pack lighting and fog; fold a broad
                // reflection of the sky into neutral metal panels, never lamps or glass.
                float x = .5f * (v[start+3] + v[start+9]);
                float y = .5f * (v[start+4] + v[start+10]);
                float z = .5f * (v[start+5] + v[start+11]);
                float px = matrix.m00()*x + matrix.m10()*y + matrix.m20()*z + matrix.m30();
                float py = matrix.m01()*x + matrix.m11()*y + matrix.m21()*z + matrix.m31();
                float pz = matrix.m02()*x + matrix.m12()*y + matrix.m22()*z + matrix.m32();
                float distance = (float)Math.sqrt(.001f + px*px + py*py + pz*pz);
                float footprint = 1f / (1f + distance * .077f);
                float incident = px*nx + py*ny + pz*nz;
                float reflected = ((px - 2*incident*nx)*up.x + (py - 2*incident*ny)*up.y
                        + (pz - 2*incident*nz)*up.z) / distance;
                float edge = 1 - Math.min(1, Math.abs(incident) / distance);
                float strip = (reflected - .28f) / (.29f - .13f * footprint);
                int hi = Math.max(red, Math.max(green, blue)), lo = Math.min(red, Math.min(green, blue));
                float metal = Math.max(0, 1f - (hi-lo)*1.6f/(hi+20f));
                float lightBand = metal * (.47f + .53f*footprint)
                        * (1f / (1f + strip*strip) + .35f*edge*edge);
                float gain = 1f - .067f*metal + .14f*lightBand;
                red   = Math.min(255, Math.round(red   * gain + 14f*lightBand));
                green = Math.min(255, Math.round(green * gain + 17f*lightBand));
                blue  = Math.min(255, Math.round(blue  * gain + 21f*lightBand));
            }
            for (int corner = 0; corner < 4; corner++) {
                int at = reverse ? (4 - corner) & 3 : corner;
                int offset = start + 3 + 3*at;
                out.vertex(matrix, v[offset], v[offset+1], v[offset+2])
                        .color(red, green, blue, alpha)
                        .uv(at == 0 || at == 3 ? .06f : .94f, at < 2 ? .06f : .94f)
                        .overlayCoords(overlay).uv2(packed).normal(nx,ny,nz).endVertex();
            }
        }
    }
}
