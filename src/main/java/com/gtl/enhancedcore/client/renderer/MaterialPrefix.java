/*
 * Static VP8L subset for the machine material loader, adapted from the
 * WebP lossless specification and org.glavo:webp 0.2.0 (Copyright 2026 Glavo).
 * Modified for streaming, worker-local bounded scratch and in-place decoding.
 * Licensed under Apache-2.0. See META-INF/asset-codecs/LICENSE-2.0.txt.
 */
package com.gtl.enhancedcore.client.renderer;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/** A little-endian VP8L bit stream and its canonical prefix codes. One arena per worker.
 * Tables only live until the current image or control plane has been decoded. */
final class MaterialPrefix {
    private static final int[] ORDER = {17, 18, 0, 1, 2, 3, 4, 5, 16, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15};
    private static final int MAX_TABLE = 1 << 20;
    private final byte[] input = new byte[32768];
    private final int[] lengths = new int[280 + 2048], codes = new int[lengths.length];
    private final int[] counts = new int[16], next = new int[16];
    private int[] table = new int[16384];
    private int used;
    private InputStream stream;
    private long bits;
    private int available, cursor, limit, remaining;

    void begin(InputStream in, int length) {
        stream = in;
        bits = 0;
        cursor = limit = available = 0;
        remaining = length;
    }

    void release() {
        stream = null;
        // A resource pack with an unusually large set of code groups must not pin it forever.
        if (table.length > 262144) table = new int[16384];
    }

    private void refill() throws IOException {
        if (cursor == limit && remaining > 0) {
            int n = Math.min(remaining, input.length);
            if (stream.readNBytes(input, 0, n) != n) throw new EOFException("Short VP8L payload");
            cursor = 0;
            limit = n;
            remaining -= n;
        }
        if (cursor + 4 <= limit) {
            int word = (input[cursor] & 255) | ((input[cursor + 1] & 255) << 8)
                    | ((input[cursor + 2] & 255) << 16) | (input[cursor + 3] << 24);
            bits |= (word & 0xffffffffL) << available;
            available += 32;
            cursor += 4;
        } else {
            while (cursor < limit) {
                bits |= (input[cursor++] & 255L) << available;
                available += 8;
            }
        }
    }

    void end() throws IOException {
        if (remaining != 0 || cursor != limit || available >= 8)
            throw new IOException("Extra data in VP8L chunk");
    }

    int read(int n) throws IOException {
        if (available < n) refill();
        int result = (int) bits & ((1 << n) - 1);
        consume(n);
        return result;
    }

    private void consume(int n) throws IOException {
        if (n > available) throw new EOFException("Truncated VP8L code");
        bits >>>= n;
        available -= n;
    }

    // The low byte of a root is its mask. A negative entry points to a second table
    // for codes longer than eight bits. Zero-extension at EOF is only for lookup:
    // consume() still checks the actual number of bits used by the selected code.
    int symbol(int root) throws IOException {
        if (available < 15) refill();
        int word = (int) bits;
        int entry = table[(root >>> 8) + (word & root & 255)];
        if (entry < 0) {
            int node = ~entry;
            entry = table[(node >>> 4) + ((word >>> 8) & ((1 << (node & 15)) - 1))];
        }
        consume(entry & 15);
        return entry >>> 4;
    }

    /** Only eat a second color-cache hit when it is already in the register and
     * covered by the primary table. No peek token is allocated for the common pair. */
    int nextColor(int root) {
        int entry = table[(root >>> 8) + ((int) bits & root & 255)];
        int n = entry & 15;
        if (entry < (280 << 4) || n > available) return -1;
        bits >>>= n;
        available -= n;
        return (entry >>> 4) - 280;
    }

    void resetTables() { used = 0; }

    private int reserve(int count) throws IOException {
        int offset = used;
        used += count;
        if (used > MAX_TABLE) throw new IOException("Too many VP8L prefix entries");
        if (used > table.length)
            table = Arrays.copyOf(table, Math.max(used, Math.min(MAX_TABLE, table.length * 2)));
        return offset;
    }

    private int single(int value) throws IOException {
        int at = reserve(1);
        table[at] = value << 4;
        return at << 8;
    }

    int tree(int alphabet) throws IOException {
        if (read(1) != 0) {
            boolean pair = read(1) != 0;
            int zero = read(read(1) == 0 ? 1 : 8);
            if (zero >= alphabet) throw new IOException("Invalid VP8L literal");
            if (!pair) return single(zero);
            int one = read(8);
            if (one >= alphabet || one == zero) throw new IOException("Invalid VP8L literal pair");
            int at = reserve(2);
            table[at] = (zero << 4) | 1;
            table[at + 1] = (one << 4) | 1;
            return (at << 8) | 1;
        }

        int mark = used;
        Arrays.fill(lengths, 0, ORDER.length, 0);
        int n = read(4) + 4;
        for (int i = 0; i < n; i++) lengths[ORDER[i]] = read(3);
        int runTree = build(ORDER.length);
        int budget = read(1) == 0 ? alphabet : read(2 + 2 * read(3)) + 2;
        if (budget > alphabet) throw new IOException("Invalid VP8L code count");
        int previous = 8, i = 0;
        while (i < alphabet && budget-- > 0) {
            int run = symbol(runTree);
            if (run < 16) {
                lengths[i++] = run;
                if (run != 0) previous = run;
            } else {
                int end = i + (run == 18 ? 11 + read(7) : 3 + read(run - 14));
                if (end > alphabet) throw new IOException("Overlong VP8L code run");
                Arrays.fill(lengths, i, end, run == 16 ? previous : 0);
                i = end;
            }
        }
        Arrays.fill(lengths, i, alphabet, 0);
        used = mark;
        return build(alphabet);
    }

    private int build(int size) throws IOException {
        Arrays.fill(counts, 0);
        int max = 0, last = -1, total = 0;
        for (int i = 0; i < size; i++) {
            int n = lengths[i];
            if (n == 0) continue;
            counts[n]++;
            total++;
            max = Math.max(max, n);
            last = i;
        }
        if (max == 0) throw new IOException("Empty VP8L tree");
        if (total == 1) return single(last);
        int code = 0;
        for (int n = 1; n <= max; n++) {
            next[n] = code;
            code += counts[n];
            if (code > (1 << n)) throw new IOException("Oversubscribed VP8L tree");
            code <<= 1;
        }
        if (code != 2 << max) throw new IOException("Incomplete VP8L tree");

        int width = 1 << Math.min(max, 8);
        int root = reserve(width);
        Arrays.fill(table, root, root + width, 0);
        for (int i = 0; i < size; i++) {
            int n = lengths[i];
            if (n == 0) continue;
            int reverse = Integer.reverse(next[n]++) >>> (32 - n);
            if (n <= 8) {
                for (int j = reverse; j < width; j += 1 << n) table[root + j] = (i << 4) | n;
            } else {
                codes[i] = reverse;
                int at = root + (reverse & 255);
                table[at] = Math.min(table[at], 8 - n);
            }
        }
        if (max > 8) {
            for (int i = root; i < root + width; i++) {
                if (table[i] >= 0) continue;
                int extra = -table[i];
                int start = reserve(1 << extra);
                table[i] = ~((start << 4) | extra);
            }
            for (int i = 0; i < size; i++) {
                int n = lengths[i];
                if (n <= 8) continue;
                int node = ~table[root + (codes[i] & 255)];
                int count = 1 << (node & 15);
                for (int j = codes[i] >>> 8; j < count; j += 1 << (n - 8))
                    table[(node >>> 4) + j] = (i << 4) | n;
            }
        }
        return (root << 8) | (width - 1);
    }
}
