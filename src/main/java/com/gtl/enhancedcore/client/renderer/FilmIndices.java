package com.gtl.enhancedcore.client.renderer;

import org.lwjgl.opengl.GL15;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * One staging buffer per optical mesh and its dedicated element buffer.
 * Each view still sorts every visible triangle. Reuse only the prefix whose
 * actual index bytes match the last upload, even across changes of view or LOD.
 */
final class FilmIndices {
    private static final int TRIANGLE_BYTES = 3 * Integer.BYTES;
    private final ByteBuffer data;
    private int validBytes;

    FilmIndices(int maxIndices) {
        data = ByteBuffer.allocateDirect(Math.multiplyExact(maxIndices, Integer.BYTES))
                .order(ByteOrder.nativeOrder());
    }

    void begin() {
        data.clear();
    }

    void triangle(int[] source, int first) {
        int a = source[first], b = source[first + 1], c = source[first + 2];
        int offset = data.position();
        if (offset < validBytes) {
            if (data.getInt(offset) == a && data.getInt(offset + 4) == b && data.getInt(offset + 8) == c) {
                data.position(offset + TRIANGLE_BYTES);
                return;
            }
            // Invalidate before writing so an interrupted update cannot reuse a stale suffix.
            validBytes = offset;
        }
        data.putInt(a).putInt(b).putInt(c);
    }

    void appendSorted(int[] source, long[] keys, int count) {
        FilmOrder.sort(keys, count);
        for (int i = 0; i < count; i++) triangle(source, (int) keys[i] * 3);
    }

    // The caller binds this mesh's VAO first and draws only the current index count.
    void upload() {
        int end = data.position();
        if (end <= validBytes) return;
        data.flip().position(validBytes);
        GL15.glBufferSubData(GL15.GL_ELEMENT_ARRAY_BUFFER, validBytes, data);
        validBytes = end;
    }
}
