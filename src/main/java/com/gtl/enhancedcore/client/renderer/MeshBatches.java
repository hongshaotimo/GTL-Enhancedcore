package com.gtl.enhancedcore.client.renderer;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;

/**
 * Decoder-local scratch for the optical field mesh. Both orders matter: the
 * shader consumes channel bits low to high, and translucent faces refer to
 * vertices in order of first occurrence. A source vertex can be in many parts.
 * Only the returned channel array is retained by the model.
 */
final class MeshBatches {
    private final Int2IntOpenHashMap byMask = new Int2IntOpenHashMap();
    private final ArrayList<Part> pool = new ArrayList<>();
    private final Vertices vertices = new Vertices();
    private int size;

    void split(ByteBuffer data, int offset, int triangles, int[] masks, int scope) throws IOException {
        if (offset < 0 || triangles < 0 || offset + 12L * triangles > data.limit())
            throw new IOException("Invalid optical triangle range");
        byMask.clear();
        size = 0;
        vertices.reserve(masks.length);
        int at = offset;
        for (int face = 0; face < triangles; face++) {
            int bits = 0;
            for (int corner = 0; corner < 3; corner++, at += 4) {
                int vertex = data.getInt(at);
                if (vertex < 0 || vertex >= masks.length) throw new IOException("Invalid optical vertex index");
                bits |= masks[vertex];
            }
            bits &= scope;
            int group = byMask.getOrDefault(bits, -1);
            if (group < 0) {
                if (Integer.bitCount(bits) > 6) throw new IOException("Too many additive optical channels");
                group = size++;
                byMask.put(bits, group);
                if (pool.size() == group) pool.add(new Part());
                Part part = pool.get(group);
                part.mask = bits;
                part.faces.clear();
            }
            pool.get(group).faces.add(face);
        }
    }

    int size() { return size; }
    Part part(int index) { return pool.get(index); }

    Vertices vertices(ByteBuffer data, int offset, Part part) {
        vertices.size = 0;
        for (int i = 0; i < part.size(); i++) {
            int at = offset + 12 * part.triangle(i);
            for (int j = 0; j < 3; j++) vertices.add(data.getInt(at + 4 * j));
        }
        return vertices;
    }

    static final class Part {
        private final IntArrayList faces = new IntArrayList();
        private int mask;
        int size() { return faces.size(); }
        int triangle(int index) { return faces.getInt(index); }
        int[] channels() {
            int[] result = new int[Integer.bitCount(mask)];
            int bits = mask;
            for (int i = 0; bits != 0; i++, bits &= bits - 1)
                result[i] = Integer.numberOfTrailingZeros(bits);
            return result;
        }
    }

    /** Sparse set. An old index is valid only when the current dense prefix
     * also points back to the same vertex. Resetting the count is sufficient. */
    static final class Vertices {
        private int[] order = new int[0], indices = new int[0];
        private int size;

        private void reserve(int count) {
            if (count > order.length) {
                int capacity = Math.max(count, order.length * 2);
                order = new int[capacity];
                indices = new int[capacity];
            }
        }

        private void add(int id) {
            int index = indices[id];
            if (index < size && order[index] == id) return;
            indices[id] = size;
            order[size++] = id;
        }

        int size() { return size; }
        int at(int index) { return order[index]; }
        int get(int id) { return indices[id]; }
    }
}
