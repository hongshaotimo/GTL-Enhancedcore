package com.gtl.enhancedcore.client.renderer;

import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.lwjgl.opengl.GL14C.*;

/** Consecutive SHM1 triangles only. Partial views submit visible runs without reordering faces. */
final class MeshRanges {
    private static final int STEP = 512 * 3;
    private static final float GUARD = .125f;
    private final float[] bounds;
    private final int count;

    private MeshRanges(int count) {
        this.count = count;
        bounds = new float[((count + STEP - 1) / STEP) * 6];
    }

    /** Runs on the existing decoder; never retains the input or copies the vertex stream. */
    static MeshRanges build(ByteBuffer raw, int vertexBytes, int count) {
        if (count < STEP * 8 || count > STEP * 1024) return null;
        ByteBuffer data = raw.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        MeshRanges result = new MeshRanges(count);
        int vertices = vertexBytes / 28;
        for (int k = 0, i = 0; i < count; k += 6) {
            float x = Float.POSITIVE_INFINITY, y = x, z = x;
            float a = -x, b = -x, c = -x;
            int end = Math.min(i + STEP, count);
            while (i < end) {
                int vertex = data.getInt(vertexBytes + i++ * 4);
                if (vertex < 0 || vertex >= vertices) return null;
                int position = vertex * 28;
                float px = data.getFloat(position), py = data.getFloat(position + 4), pz = data.getFloat(position + 8);
                x = Math.min(x, px); y = Math.min(y, py); z = Math.min(z, pz);
                a = Math.max(a, px); b = Math.max(b, py); c = Math.max(c, pz);
            }
            if (!Float.isFinite(x + y + z + a + b + c)) return null;
            result.bounds[k] = x - GUARD;
            result.bounds[k + 1] = y - GUARD;
            result.bounds[k + 2] = z - GUARD;
            result.bounds[k + 3] = a + GUARD;
            result.bounds[k + 4] = b + GUARD;
            result.bounds[k + 5] = c + GUARD;
        }
        return result;
    }

    /** Per-model frustum planes reused across meshes. A dropped mask bit can
     * only preserve additional triangles; all rejection still uses the guarded leaf bounds. */
    static final class Planes {
        private final Matrix4f clip = new Matrix4f();
        private final Vector4f[] planes = {
                new Vector4f(), new Vector4f(), new Vector4f(),
                new Vector4f(), new Vector4f(), new Vector4f()
        };

        void set(Matrix4f view, Matrix4f proj) {
            clip.set(proj).mul(view);
            for (int i = 0; i < 6; i++) clip.frustumPlane(i, planes[i]);
        }

        int active(Vector3f lo, Vector3f hi) {
            int mask = 0;
            for (int i = 0; i < 6; i++) {
                var p = planes[i];
                float d = p.x * (p.x < 0 ? hi.x : lo.x) + p.y * (p.y < 0 ? hi.y : lo.y)
                        + p.z * (p.z < 0 ? hi.z : lo.z) + p.w;
                if (!(d > .25f)) mask |= 1 << i;
            }
            return mask;
        }
    }

    /** Bound VAO, original EBO. False indicates no range intersects the current frustum. */
    boolean draw(FrustumIntersection frustum, int mask) {
        if (mask == 0) {
            glDrawElements(GL_TRIANGLES, count, GL_UNSIGNED_INT, 0L);
            return true;
        }
        try (var stack = MemoryStack.stackPush()) {
            int maxRuns = (bounds.length / 6 + 1) / 2;
            var counts = stack.mallocInt(maxRuns);
            var offsets = stack.mallocPointer(maxRuns);
            int first = -1;
            for (int pos = 0, k = 0; k < bounds.length; k += 6, pos += STEP) {
                if (frustum.intersectAab(bounds[k], bounds[k + 1], bounds[k + 2],
                        bounds[k + 3], bounds[k + 4], bounds[k + 5], mask) < 0) {
                    if (first == -1) first = pos;
                } else if (first != -1) {
                    counts.put(pos - first);
                    offsets.put(first * 4L);
                    first = -1;
                }
            }
            if (first != -1) {
                counts.put(count - first);
                offsets.put(first * 4L);
            }
            if (counts.position() == 0) return false;
            if (counts.position() == 1) glDrawElements(GL_TRIANGLES, counts.get(0), GL_UNSIGNED_INT, offsets.get(0));
            else glMultiDrawElements(GL_TRIANGLES, counts.flip(), GL_UNSIGNED_INT, offsets.flip());
            return true;
        }
    }
}
