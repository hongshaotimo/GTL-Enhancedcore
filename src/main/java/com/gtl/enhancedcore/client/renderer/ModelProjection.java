package com.gtl.enhancedcore.client.renderer;

import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Draw-local scratch. The returned vector is valid until the next calculation. */
final class ModelProjection {
    private final Matrix4f matrix = new Matrix4f();
    private final Vector4f result = new Vector4f();

    /**
     * Conservative NDC for an unfiltered, same-pixel composite. With positive homogeneous w, each
     * projected coordinate attains its extrema at vertices of the box. Near-plane crossings,
     * camera-inside views, orthographic previews and non-finite inputs keep the original full quad.
     */
    Vector4f rectangle(Matrix4f view, Matrix4f projection, AABB box, int width, int height) {
        if (!affine(view) || projection.m33() != 0 || width <= 0 || height <= 0) return full();
        matrix.set(projection).mul(view);
        float left = 1, bottom = 1, right = -1, top = -1;
        for (int i = 0; i < 8; i++) {
            result.set((float) ((i & 1) == 0 ? box.minX : box.maxX),
                    (float) ((i & 2) == 0 ? box.minY : box.maxY),
                    (float) ((i & 4) == 0 ? box.minZ : box.maxZ), 1).mul(matrix);
            if (!result.isFinite() || result.w <= 1 || result.z <= -result.w) return full();
            float x = result.x / result.w, y = result.y / result.w;
            left = Math.min(left, x);
            right = Math.max(right, x);
            bottom = Math.min(bottom, y);
            top = Math.max(top, y);
        }
        if (left >= right || bottom >= top) return full();
        // Three pixels of guard on each edge, plus headroom for CPU/GPU matrix rounding.
        float dx = 6f / width + .0005f, dy = 6f / height + .0005f;
        return result.set(Math.max(-1, left - dx), Math.max(-1, bottom - dy),
                Math.min(1, right + dx), Math.min(1, top + dy));
    }

    private static boolean affine(Matrix4f view) {
        return view.m03() == 0 && view.m13() == 0 && view.m23() == 0 && view.m33() == 1;
    }

    Vector4f full() { return result.set(-1, -1, 1, 1); }
}
