package com.gtl.enhancedcore.common.structure;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;

/** Lossless, dimension-checked storage for generated multiblock aisles. */
public final class StructureData {
    private final int width, height, depth;
    private final int[] rowIds;
    // Sample an actual GT rule per file symbol without walking the finished volume.
    // Flat offset + 1 (0 = absent). Built alongside the occupancy mask of each distinct row.
    private final int[] first;
    private final int[] last;
    private final byte[][] rows;

    private StructureData(int width, int height, int depth, int[] rowIds, byte[][] rows, int[] first, int[] last) {
        this.width = width;
        this.height = height;
        this.depth = depth;
        this.rowIds = rowIds;
        this.rows = rows;
        this.first = first;
        this.last = last;
    }

    public static StructureData read(InputStream input) throws IOException {
        if (input == null) throw new IOException("Missing structure resource");
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(input, 8192), StandardCharsets.US_ASCII))) {
            String header = reader.readLine();
            if (header == null) throw new IOException("Missing structure dimensions");
            String[] dimensions = header.split(" ");
            if (dimensions.length != 3) throw new IOException("Invalid structure dimensions: " + header);
            int width, height, depth;
            try {
                width = Integer.parseInt(dimensions[0]);
                height = Integer.parseInt(dimensions[1]);
                depth = Integer.parseInt(dimensions[2]);
            } catch (NumberFormatException e) {
                throw new IOException("Invalid structure dimensions: " + header, e);
            }
            if (width <= 0 || height <= 0 || depth <= 0 || width > 512 || height > 512 || depth > 512
                    || (long) width * height * depth > 45_000_000L) {
                throw new IOException("Structure dimensions exceed supported bounds: " + header);
            }
            int[] rowIds = new int[depth * height];
            var rows = new ArrayList<byte[]>();
            int[] first = new int[128], last = new int[128];
            // Never allocate a String for the (often tens of thousands of) identical rows.
            // The lookup key borrows the scratch buffer; only copies are published in the table.
            var rowPool = new HashMap<Row, Integer>();
            var scratch = new Row(new char[width]);
            for (int z = 0; z < depth; z++) {
                for (int y = 0; y < height; y++) {
                    if (!readRow(reader, scratch.text)) {
                        throw new IOException("Invalid structure row at aisle " + z + ", row " + y);
                    }
                    Integer id = rowPool.get(scratch);
                    if (id == null) {
                        id = rows.size();
                        rows.add(pack(scratch.text, (z * height + y) * width, first, last));
                        rowPool.put(new Row(scratch.text.clone()), id);
                    }
                    rowIds[z * height + y] = id;
                }
            }
            if (reader.read() != -1) throw new IOException("Unexpected trailing structure data");
            return new StructureData(width, height, depth, rowIds, rows.toArray(byte[][]::new), first, last);
        }
    }

    // Match BufferedReader.readLine: LF, CRLF, CR and an unterminated final row.
    private static boolean readRow(BufferedReader reader, char[] line) throws IOException {
        for (int offset = 0; offset < line.length;) {
            int read = reader.read(line, offset, line.length - offset);
            if (read < 0) return false;
            offset += read;
        }
        for (char c : line) if (c == '\r' || c == '\n') return false;
        int end = reader.read();
        if (end != '\r') return end == '\n' || end < 0;
        reader.mark(1);
        if (reader.read() != '\n') reader.reset();
        return true;
    }

    private record Row(char[] text) {
        @Override public int hashCode() { return Arrays.hashCode(text); }
        @Override public boolean equals(Object other) {
            return other instanceof Row row && Arrays.equals(text, row.text);
        }
    }

    // Per distinct row: one occupancy bit per cell, then every non-space ASCII symbol in order.
    // The mask is also the O(1) index for a distant shell; no per-machine geometry is retained.
    private static byte[] pack(char[] line, int base, int[] first, int[] last) {
        int mask = (line.length + 7) >>> 3;
        int count = 0;
        for (char c : line) if (c != ' ') count++;
        byte[] packed = new byte[mask + count];
        for (int x = 0; x < line.length; x++) {
            if (line[x] == ' ') continue;
            packed[x >>> 3] |= (byte) (1 << (x & 7));
            packed[mask++] = (byte) line[x];
            int symbol = line[x];
            if (symbol < first.length) {
                if (first[symbol] == 0) first[symbol] = base + x + 1;
                last[symbol] = base + x + 1;
            }
        }
        return packed;
    }

    private static boolean occupied(byte[] row, int x) {
        return (row[x >>> 3] & (1 << (x & 7))) != 0;
    }

    boolean dimensions(int w, int h, int d) { return width == w && height == h && depth == d; }
    int first(int symbol) { return first[symbol] - 1; }
    int last(int symbol) { return last[symbol] - 1; }

    // Return the unconstrained symbol outside the template. Inspect at most 64 mask bytes.
    int symbol(int x, int y, int z) {
        if (!required(x, y, z)) return ' ';
        byte[] row = rows[rowIds[z * height + y]];
        int offset = (width + 7) >>> 3, end = x >>> 3;
        for (int i = 0; i < end; i++) offset += Integer.bitCount(row[i] & 255);
        offset += Integer.bitCount(row[end] & ((1 << (x & 7)) - 1));
        return row[offset] & 255;
    }

    boolean required(int x, int y, int z) {
        return x >= 0 && x < width && y >= 0 && y < height && z >= 0 && z < depth
                && occupied(rows[rowIds[z * height + y]], x);
    }

    /** Decode each row once per caller. Shared strings are immutable; each aisle array is private. */
    public void forEachAisle(Consumer<String[]> consumer) {
        String[] decoded = new String[rows.length];
        byte[] line = new byte[width];
        for (int i = 0; i < rows.length; i++) {
            byte[] row = rows[i];
            int symbol = (width + 7) >>> 3;
            for (int x = 0; x < width; x++) line[x] = occupied(row, x) ? row[symbol++] : (byte) ' ';
            decoded[i] = new String(line, StandardCharsets.US_ASCII);
        }
        for (int z = 0; z < depth; z++) {
            String[] aisle = new String[height];
            for (int y = 0; y < height; y++) aisle[y] = decoded[rowIds[z * height + y]];
            consumer.accept(aisle);
        }
    }
}
