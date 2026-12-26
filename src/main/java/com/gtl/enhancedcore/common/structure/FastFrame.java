package com.gtl.enhancedcore.common.structure;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Objects;

/**
 * RFC 8878 decoder for the pinned SHZ2 model frames. Caller must already have
 * authenticated the directory AND this compressed frame. This accepts only
 * single-segment frames with a 1-, 2- or 4-byte content size, checksum and no dictionary.
 * One instance belongs to one exclusively leased workspace. No input, output,
 * or history is retained between calls.
 */
final class FastFrame {
    private static final VarHandle U64 = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    private static final VarHandle U32 = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    private static final int BLOCK = 1 << 17;
    private static final int MAX_RAW = (8 << 20) - 64, MAX_CODED = (4 << 20) - 64;

    private final byte[] literals = new byte[BLOCK + 8];
    private final byte[] weights = new byte[256];
    private final int[] rank = new int[12];
    private final int[] prefix = new int[1 << 11];
    private final Fse ll = new Fse(9, 36), of = new Fse(8, 29), ml = new Fse(9, 53);
    private final Fse tree = new Fse(6, 12);
    private int first, second, third, literalCount, prefixLog;

    private static int log(int positive) { return 31 - Integer.numberOfLeadingZeros(positive); }
    private static int u16(byte[] a, int p) { return (a[p] & 255) | ((a[p + 1] & 255) << 8); }
    private static int u32(byte[] a, int p) { return (int) U32.get(a, p); }
    private static long u64(byte[] a, int p) { return (long) U64.get(a, p); }
    private static IOException invalid() { return new IOException("Malformed or unsupported SHZ2 frame"); }

    int decompress(byte[] src, int offset, int size, byte[] out, int at, int max) throws IOException {
        Objects.checkFromIndexSize(offset, size, src.length);
        Objects.checkFromIndexSize(at, max, out.length);
        if (src == out || size < 14 || size > MAX_CODED || u32(src, offset) != 0xfd2fb528) throw invalid();
        int flags = src[offset + 4] & 255;
        int raw, cursor;
        switch (flags) {
            case 0x24 -> { raw = src[offset + 5] & 255; cursor = offset + 6; }
            case 0x64 -> { raw = u16(src, offset + 5) + 256; cursor = offset + 7; }
            case 0xa4 -> { raw = u32(src, offset + 5); cursor = offset + 9; }
            default -> throw invalid();
        }
        if (raw <= 0 || raw > MAX_RAW || raw > max) throw invalid();
        int end = offset + size - 4;
        int write = at, limit = at + raw;
        first = 1; second = 4; third = 8;
        prefixLog = 0;
        ll.log = of.log = ml.log = -1;
        boolean last;
        do {
            if (end - cursor < 3) throw invalid();
            int header = u32(src, cursor) & 0xffffff;
            cursor += 3;
            last = (header & 1) != 0;
            int type = header >>> 1 & 3, length = header >>> 3;
            if (length > BLOCK || length > raw) throw invalid();
            int next = cursor + (type == 1 ? 1 : length);
            if (next > end) throw invalid();
            if (type == 2) {
                int seq = readLiterals(src, cursor, next);
                write = sequences(src, seq, next, out, at, write, write + Math.min(BLOCK, limit - write));
            } else {
                if (length > limit - write) throw invalid();
                if (type == 0) System.arraycopy(src, cursor, out, write, length);
                else if (type == 1) Arrays.fill(out, write, write + length, src[cursor]);
                else throw invalid();
                write += length;
            }
            cursor = next;
        } while (!last);
        if (cursor != end || write != limit || checksum(out, at, raw) != u32(src, end)) throw invalid();
        return raw;
    }

    // Forward metadata reader. Four checksum bytes follow the final block, so
    // the unaligned load is safe at every checked metadata byte. Logical bit
    // consumption is checked against the substream boundary independently.
    private static int forward(byte[] src, int p, int bit) {
        return u32(src, p + (bit >>> 3)) >>> (bit & 7);
    }

    // Reverse stream cursor = number of bits left before the terminator.
    // All streams are preceded by the frame and block headers (at least 9 bytes). At most
    // 57 high bits of each aligned window are used, without a refill object.
    private static int payloadBits(byte[] src, int begin, int end) throws IOException {
        if (end <= begin || src[end - 1] == 0) throw invalid();
        return (end - begin - 1) * 8 + log(src[end - 1] & 255);
    }
    private static long window(byte[] src, int begin, int remaining) {
        return u64(src, begin + ((remaining + 7) >>> 3) - 8) << (-remaining & 7);
    }
    private static int top(long word, int n) {
        // n in [0, 23]. Shifting a 31-bit value also handles n == 0.
        return (int) (word >>> 33) >>> (31 - n);
    }

    // Each state packs the numeric payload (low 24 bits + 8 extra-bit count),
    // the state-transition bit count, and the state-transition baseline.
    private static final class Fse {
        final int maxLog;
        final int[] frequency, rank;
        final long[] states;
        int log = -1;

        Fse(int maxLog, int symbols) {
            this.maxLog = maxLog;
            this.frequency = new int[symbols];
            this.rank = new int[symbols];
            this.states = new long[1 << maxLog];
        }

        int header(byte[] src, int p, int end, int[] values) throws IOException {
            if (p >= end) throw invalid();
            int accuracy = (src[p] & 15) + 5;
            if (accuracy > maxLog) throw invalid();
            int remaining = 1 << accuracy, bit = 4, available = (end - p) * 8, symbols = 0, nonzero = 0;
            while (remaining != 0) {
                if (symbols == frequency.length || bit >= available) throw invalid();
                int width = log(remaining + 1) + 1;
                int half = 1 << (width - 1), threshold = 2 * half - remaining - 2;
                int v = forward(src, p, bit) & (2 * half - 1);
                if ((v & (half - 1)) < threshold) {
                    v &= half - 1;
                    width--;
                } else if (v >= half) v -= threshold;
                bit += width;
                int count = v - 1;
                frequency[symbols++] = count;
                if (count != 0) {
                    remaining -= Math.abs(count);
                    nonzero++;
                } else {
                    int zeros;
                    do {
                        if (bit + 2 > available) throw invalid();
                        zeros = forward(src, p, bit) & 3;
                        bit += 2;
                        if (symbols + zeros > frequency.length) throw invalid();
                        for (int i = 0; i < zeros; i++) frequency[symbols++] = 0;
                    } while (zeros == 3);
                }
            }
            if (bit > available || nonzero < 2) throw invalid();
            build(accuracy, symbols, values);
            return p + ((bit + 7) >>> 3);
        }

        void build(int accuracy, int symbols, int[] values) {
            log = accuracy;
            int size = 1 << accuracy, high = size;
            for (int symbol = 0; symbol < symbols; symbol++) {
                int f = frequency[symbol];
                if (f < 0) states[--high] = symbol;
                rank[symbol] = Math.abs(f);
            }
            int step = (size >>> 1) + (size >>> 3) + 3;
            int place = 0;
            for (int symbol = 0; symbol < symbols; symbol++) {
                for (int i = frequency[symbol]; i > 0; i--) {
                    states[place] = symbol;
                    do { place = (place + step) & (size - 1); } while (place >= high);
                }
            }
            for (int i = 0; i < size; i++) {
                int symbol = (int) states[i];
                int slot = rank[symbol]++;
                int bits = accuracy - log(slot);
                int start = (slot << bits) - size;
                int payload = values == null ? symbol : values[symbol];
                states[i] = (long) start << 40 | (long) bits << 32 | payload;
            }
        }

        int load(byte[] src, int p, int end, int mode, int[] values, Fse predefined) throws IOException {
            if (mode == 3) {
                if (log < 0) throw invalid();
            } else if (mode == 2) {
                return header(src, p, end, values);
            } else if (mode == 1) {
                if (p >= end) throw invalid();
                int symbol = src[p++] & 255;
                if (symbol >= frequency.length) throw invalid();
                log = 0;
                states[0] = values == null ? symbol : values[symbol];
            } else {
                log = predefined.log;
                System.arraycopy(predefined.states, 0, states, 0, 1 << log);
            }
            return p;
        }
    }

    private static int[] lengths(int start, int direct, int... widths) {
        int[] entries = new int[direct + widths.length];
        for (int i = 0; i < entries.length; i++) {
            int n = i < direct ? 0 : widths[i - direct];
            entries[i] = start | (n << 24);
            start += 1 << n;
        }
        return entries;
    }
    private static Fse preset(int log, int[] values, int... distribution) {
        Fse result = new Fse(log, distribution.length);
        System.arraycopy(distribution, 0, result.frequency, 0, distribution.length);
        result.build(log, distribution.length, values);
        return result;
    }

    // RFC 8878 sections 3.1.1.3.2.1.1 and 3.1.1.3.2.2.
    private static final int[] LITERALS = lengths(0, 16, 1,1,1,1,2,2,3,3,4,6,7,8,9,10,11,12,13,14,15,16);
    private static final int[] MATCHES = lengths(3, 32, 1,1,1,1,2,2,3,3,4,4,5,7,8,9,10,11,12,13,14,15,16);
    private static final Fse LL_DEFAULT = preset(6, LITERALS,
            4,3,2,2,2,2,2,2,2,2,2,2,2,1,1,1,
            2,2,2,2,2,2,2,2,2,3,2,1,1,1,1,1,-1,-1,-1,-1);
    private static final Fse ML_DEFAULT = preset(6, MATCHES,
            1,4,3,2,2,2,2,2,2,1,1,1,1,1,1,1,
            1,1,1,1,1,1,1,1,1,1,1,1,1,1,1,1,
            1,1,1,1,1,1,1,1,1,1,1,1,1,1,-1,-1,-1,-1,-1,-1,-1);
    private static final Fse OF_DEFAULT = preset(5, null,
            1,1,1,1,1,1,2,2,2,1,1,1,1,1,1,1,
            1,1,1,1,1,1,1,1,-1,-1,-1,-1,-1);

    private static int nextBits(long row) { return (int) (row >>> 32) & 255; }
    private static int nextBase(long row) { return (int) (row >>> 40); }

    private int weightStream(byte[] src, int p, int end) throws IOException {
        int base = tree.header(src, p, end, null);
        int left = payloadBits(src, base, end), width = tree.log;
        if (left < 2 * width) throw invalid();
        long init = window(src, base, left);
        int a = top(init, width), b = top(init << width, width);
        left -= 2 * width;
        int count = 0;
        while (count < 254) {
            long row = tree.states[a];
            weights[count++] = (byte) row;
            int n = nextBits(row);
            if (n > left) {
                weights[count++] = (byte) tree.states[b];
                return count;
            }
            a = b;
            b = nextBase(row) + top(window(src, base, left), n);
            left -= n;
        }
        throw invalid();
    }

    private int readTree(byte[] src, int p, int end) throws IOException {
        if (p >= end) throw invalid();
        int descriptor = src[p++] & 255, count;
        if (descriptor >= 128) {
            count = descriptor - 127;
            int bytes = (count + 1) >>> 1;
            if (end - p < bytes) throw invalid();
            for (int i = 0; i < count; i++) {
                int v = src[p + (i >>> 1)] & 255;
                weights[i] = (byte) ((i & 1) == 0 ? v >>> 4 : v & 15);
            }
            p += bytes;
        } else {
            if (descriptor == 0 || end - p < descriptor) throw invalid();
            count = weightStream(src, p, p + descriptor);
            p += descriptor;
        }
        Arrays.fill(rank, 0);
        int occupied = 0;
        for (int k = 0; k < count; k++) {
            int w = weights[k];
            if (w > 11) throw invalid();
            if (w > 0) {
                occupied += 1 << (w - 1);
                rank[w]++;
            }
        }
        int width = log(occupied) + 1;
        if (width < 1 || width > 11) throw invalid();
        int missing = (1 << width) - occupied;
        if (Integer.bitCount(missing) != 1) throw invalid();
        int last = log(missing) + 1;
        weights[count++] = (byte) last;
        rank[last]++;
        if (rank[1] < 2 || (rank[1] & 1) != 0) throw invalid();
        int order = 0;
        for (int w = 1; w <= width; w++) {
            int n = rank[w];
            rank[w] = order;
            order += n << (w - 1);
        }
        for (int symbol = 0; symbol < count; symbol++) {
            int w = weights[symbol];
            if (w == 0) continue;
            int start = rank[w];
            int next = start + (1 << (w - 1));
            Arrays.fill(prefix, start, next, symbol | ((width + 1 - w) << 8));
            rank[w] = next;
        }
        prefixLog = width;
        return p;
    }

    private void huffman(byte[] src, int p, int left, int dst, int stop) throws IOException {
        int shift = 64 - prefixLog;
        int[] codes = prefix;
        byte[] bytes = literals;
        // Five symbols need at most 55 bits including the last prefix lookup.
        while (dst <= stop - 5 && left >= 55) {
            long bits = window(src, p, left);
            int a = codes[(int) (bits >>> shift)];
            bits <<= a >>> 8;
            int b = codes[(int) (bits >>> shift)];
            bits <<= b >>> 8;
            int c = codes[(int) (bits >>> shift)];
            bits <<= c >>> 8;
            int d = codes[(int) (bits >>> shift)];
            bits <<= d >>> 8;
            int e = codes[(int) (bits >>> shift)];
            bytes[dst] = (byte) a;
            bytes[dst + 1] = (byte) b;
            bytes[dst + 2] = (byte) c;
            bytes[dst + 3] = (byte) d;
            bytes[dst + 4] = (byte) e;
            dst += 5;
            left -= (a >>> 8) + (b >>> 8) + (c >>> 8) + (d >>> 8) + (e >>> 8);
        }
        while (dst < stop) {
            int code = codes[(int) (window(src, p, left) >>> shift)];
            left -= code >>> 8;
            if (left < 0) throw invalid();
            bytes[dst++] = (byte) code;
        }
        if (left != 0) throw invalid();
    }

    // Four independent prefixes can issue together. Finish each stream at
    // its own exact bit boundary with the one-stream decoder.
    private void interleave(byte[] src, int a, int b, int c, int d, int end, int chunk, int length) throws IOException {
        int wa = payloadBits(src, a, b), wb = payloadBits(src, b, c);
        int wc = payloadBits(src, c, d), wd = payloadBits(src, d, end);
        int shift = 64 - prefixLog, i = 0;
        int[] codes = prefix;
        while (i <= length - 3 * chunk - 5 && wa >= 55 && wb >= 55 && wc >= 55 && wd >= 55) {
            long x = window(src, a, wa), y = window(src, b, wb);
            long z = window(src, c, wc), w = window(src, d, wd);
            for (int j = 0; j < 5; j++, i++) {
                int p = codes[(int) (x >>> shift)], q = codes[(int) (y >>> shift)];
                int r = codes[(int) (z >>> shift)], s = codes[(int) (w >>> shift)];
                literals[i] = (byte) p;
                literals[i + chunk] = (byte) q;
                literals[i + chunk * 2] = (byte) r;
                literals[i + chunk * 3] = (byte) s;
                x <<= p >>> 8; y <<= q >>> 8; z <<= r >>> 8; w <<= s >>> 8;
                wa -= p >>> 8; wb -= q >>> 8; wc -= r >>> 8; wd -= s >>> 8;
            }
        }
        huffman(src, a, wa, i, chunk);
        huffman(src, b, wb, chunk + i, chunk * 2);
        huffman(src, c, wc, 2 * chunk + i, chunk * 3);
        huffman(src, d, wd, 3 * chunk + i, length);
    }

    private int readLiterals(byte[] src, int p, int end) throws IOException {
        if (end - p < 2) throw invalid();
        int h = u32(src, p), type = h & 3, form = (h >>> 2) & 3;
        if (type < 2) {
            int n;
            if ((form & 1) == 0) { n = (h >>> 3) & 31; p++; }
            else if (form == 1) { n = (h >>> 4) & 4095; p += 2; }
            else { n = (h >>> 4) & 0xfffff; p += 3; }
            int bytes = type == 0 ? n : 1;
            if (n > BLOCK || bytes >= end - p) throw invalid();
            literalCount = n;
            if (type == 0) System.arraycopy(src, p, literals, 0, n);
            else Arrays.fill(literals, 0, n, src[p]);
            return p + bytes;
        }
        int length, coded;
        if (form < 2) {
            length = (h >>> 4) & 1023;
            coded = (h >>> 14) & 1023;
            p += 3;
        } else if (form == 2) {
            length = (h >>> 4) & 16383;
            coded = h >>> 18;
            p += 4;
        } else {
            if (end - p < 6) throw invalid();
            length = (h >>> 4) & 0x3ffff;
            coded = (h >>> 22) | ((src[p + 4] & 255) << 10);
            p += 5;
        }
        if (length > BLOCK || coded >= end - p) throw invalid();
        int next = p + coded;
        if (type == 2) p = readTree(src, p, next);
        if (prefixLog == 0) throw invalid();
        if (form == 0) huffman(src, p, payloadBits(src, p, next), 0, length);
        else {
            int chunk = (length + 3) >>> 2;
            if (next - p < 10 || chunk * 3 > length) throw invalid();
            int a = p + 6, b = a + u16(src, p);
            int c = b + u16(src, p + 2), d = c + u16(src, p + 4);
            if (d >= next) throw invalid();
            interleave(src, a, b, c, d, next, chunk, length);
        }
        literalCount = length;
        return next;
    }

    private int sequences(byte[] src, int p, int end, byte[] out, int start, int write, int limit) throws IOException {
        if (p >= end) throw invalid();
        int count = src[p++] & 255;
        if (count == 0) {
            if (p != end || literalCount > limit - write) throw invalid();
            System.arraycopy(literals, 0, out, write, literalCount);
            return write + literalCount;
        }
        if (count == 255) {
            if (end - p < 2) throw invalid();
            count = 0x7f00 + u16(src, p);
            p += 2;
        } else if (count >= 128) {
            if (p >= end) throw invalid();
            count = ((count & 127) << 8) + (src[p++] & 255);
        }
        if (p >= end || count == 0 || count > (limit - write) / 3) throw invalid();
        int flags = src[p++] & 255;
        if ((flags & 3) != 0) throw invalid();
        p = ll.load(src, p, end, flags >>> 6, LITERALS, LL_DEFAULT);
        p = of.load(src, p, end, flags >>> 4 & 3, null, OF_DEFAULT);
        p = ml.load(src, p, end, flags >>> 2 & 3, MATCHES, ML_DEFAULT);
        int left = payloadBits(src, p, end);
        long word = window(src, p, left);
        int li = top(word, ll.log);
        int oi = top(word << ll.log, of.log);
        int mi = top(word << (ll.log + of.log), ml.log);
        left -= ll.log + of.log + ml.log;
        if (left < 0) throw invalid();
        long[] ls = ll.states, ms = ml.states, os = of.states;
        int consumed = 0, r1 = first, r2 = second, r3 = third;
        for (int index = 0; index < count; index++) {
            long literal = ls[li], match = ms[mi], offset = os[oi];
            int ob = (int) offset;
            int mb = (int) match >>> 24, lb = (int) literal >>> 24;
            if (ob > 23) throw invalid();
            word = window(src, p, left);
            int distance = (1 << ob) + top(word, ob);
            int length = ((int) match & 0xffffff) + top(word << ob, mb);
            int run = ((int) literal & 0xffffff) + top(word << (ob + mb), lb);
            int extra = ob + mb + lb;
            left -= extra;
            if (left < 0) throw invalid();
            if (index + 1 < count) {
                int nl = nextBits(literal), nm = nextBits(match), no = nextBits(offset);
                int used = nl + nm + no;
                word = extra + used <= 57 ? word << extra : window(src, p, left);
                li = nextBase(literal) + top(word, nl);
                mi = nextBase(match) + top(word << nl, nm);
                oi = nextBase(offset) + top(word << (nl + nm), no);
                left -= used;
                if (left < 0) throw invalid();
            }
            if (distance > 3) {
                distance -= 3;
                r3 = r2; r2 = r1; r1 = distance;
            } else {
                int slot = distance + (run == 0 ? 1 : 0);
                if (slot == 1) distance = r1;
                else if (slot == 2) { distance = r2; r2 = r1; r1 = distance; }
                else {
                    distance = slot == 3 ? r3 : r1 - 1;
                    r3 = r2; r2 = r1; r1 = distance;
                }
            }
            if (run > literalCount - consumed || run + length > limit - write) throw invalid();
            // Short runs dominate these models. The padded literal buffer allows
            // one long load even at the last literal. Any speculative bytes are
            // inside the output limit and overwritten before becoming history.
            if (run <= 8 && limit - write >= 8) U64.set(out, write, u64(literals, consumed));
            else if (run != 0) System.arraycopy(literals, consumed, out, write, run);
            write += run;
            consumed += run;
            if (distance <= 0 || distance > write - start) throw invalid();
            if (length <= 16 && distance >= 4 && limit - write >= 16) {
                // Four-byte steps permit overlap down to a period of four.
                // Never read a source byte until the previous step wrote it.
                for (int i = 0; i < 16; i += 4) U32.set(out, write + i, u32(out, write + i - distance));
            } else if (distance >= length) System.arraycopy(out, write - distance, out, write, length);
            else if (distance == 1) Arrays.fill(out, write, write + length, out[write - 1]);
            else expand(out, write, distance, length);
            write += length;
        }
        if (left != 0 || literalCount - consumed > limit - write) throw invalid();
        first = r1; second = r2; third = r3;
        System.arraycopy(literals, consumed, out, write, literalCount - consumed);
        return write + literalCount - consumed;
    }

    // The source can overlap the destination. Expand the initialized period
    // by powers of two, never reading bytes beyond those already produced.
    private static void expand(byte[] out, int dst, int distance, int length) {
        int src = dst - distance;
        while (distance < length) {
            System.arraycopy(out, src, out, dst, distance);
            dst += distance;
            length -= distance;
            distance *= 2;
        }
        System.arraycopy(out, src, out, dst, length);
    }

    // Frame_Content_Checksum: lower 32 bits of XXH64 of the produced data, seed 0.
    private static final long P1 = 0x9e3779b185ebca87L, P2 = 0xc2b2ae3d27d4eb4fL;
    private static final long P3 = 0x165667b19e3779f9L, P4 = 0x85ebca77c2b2ae63L, P5 = 0x27d4eb2f165667c5L;
    private static long lane(long h, long v) { return Long.rotateLeft(h + P2 * v, 31) * P1; }
    private static long merge(long h, long v) { return (h ^ lane(0, v)) * P1 + P4; }
    private static int checksum(byte[] out, int p, int length) {
        long h = P5;
        int stop = p + length;
        if (length >= 32) {
            long a = P1 + P2, b = P2, c = 0, d = -P1;
            do {
                a = lane(a, u64(out, p));
                b = lane(b, u64(out, p + 8));
                c = lane(c, u64(out, p + 16));
                d = lane(d, u64(out, p + 24));
                p += 32;
            } while (p <= stop - 32);
            h = Long.rotateLeft(a, 1) + Long.rotateLeft(b, 7) + Long.rotateLeft(c, 12) + Long.rotateLeft(d, 18);
            h = merge(merge(merge(merge(h, a), b), c), d);
        }
        h += length;
        while (p <= stop - 8) {
            h = Long.rotateLeft(h ^ lane(0, u64(out, p)), 27) * P1 + P4;
            p += 8;
        }
        if (p <= stop - 4) {
            h = Long.rotateLeft(h ^ (u32(out, p) & 0xffffffffL) * P1, 23) * P2 + P3;
            p += 4;
        }
        while (p < stop) h = Long.rotateLeft(h ^ (out[p++] & 255) * P5, 11) * P1;
        h = (h ^ (h >>> 33)) * P2;
        h = (h ^ (h >>> 29)) * P3;
        return (int) (h ^ (h >>> 32));
    }
}
