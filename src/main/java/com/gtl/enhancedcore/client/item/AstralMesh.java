package com.gtl.enhancedcore.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** ModelPart pixel coordinates. The mesh, including the path of each moving highlight, is baked once. */
final class AstralMesh {
    private final Face[] faces;

    private AstralMesh(List<Face> faces) {
        this.faces = faces.toArray(Face[]::new);
    }

    void render(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay) {
        Vector3f normal = new Vector3f();
        for (Face face : faces) {
            pose.normal().transform(face.normal, normal).normalize();
            emit(face.a, normal, pose, buffer, light, overlay);
            emit(face.b, normal, pose, buffer, light, overlay);
            emit(face.c, normal, pose, buffer, light, overlay);
            emit(face.d, normal, pose, buffer, light, overlay);
        }
    }

    private static void emit(Point point, Vector3f normal, PoseStack.Pose pose, VertexConsumer buffer,
                             int light, int overlay) {
        int color = point.argb;
        buffer.vertex(pose.pose(), point.x / 16F, point.y / 16F, point.z / 16F)
                .color((color >>> 16) & 255, (color >>> 8) & 255, color & 255, color >>> 24)
                .uv(0.5F, 0.5F).overlayCoords(overlay).uv2(light)
                .normal(normal.x, normal.y, normal.z).endVertex();
    }

    static int blend(int from, int to, float amount) {
        int color = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int channel = Math.round(Mth.lerp(amount, (from >>> shift) & 255, (to >>> shift) & 255));
            color |= channel << shift;
        }
        return color;
    }

    record Point(float x, float y, float z, int argb) {}

    private record Face(Point a, Point b, Point c, Point d, Vector3f normal) {}

    static final class Builder {
        private final List<Face> faces = new ArrayList<>();

        AstralMesh bake() {
            return new AstralMesh(faces);
        }

        void face(Point a, Point b, Point c, Point d) {
            // Sum both triangle normals. A quad at a feather tip has only one nondegenerate triangle.
            var ab = new Vector3f(b.x - a.x, b.y - a.y, b.z - a.z);
            var ac = new Vector3f(c.x - a.x, c.y - a.y, c.z - a.z);
            var ad = new Vector3f(d.x - a.x, d.y - a.y, d.z - a.z);
            Vector3f normal = ab.cross(ac).add(ac.cross(ad));
            if (normal.lengthSquared() > 1E-9F) faces.add(new Face(a, b, c, d, normal.normalize()));
        }

        void triangle(Point a, Point b, Point c) {
            face(a, b, c, c);
        }
    }
}
