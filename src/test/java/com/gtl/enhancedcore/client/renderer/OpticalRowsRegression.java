package com.gtl.enhancedcore.client.renderer;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.util.Random;

/** Compares the animation fast path against the original streaming reader, including short reads. */
public final class OpticalRowsRegression {
    private OpticalRowsRegression() {}

    public static int run() {
        // 143 and 1800 share a cache slot. Repeat both after switching to and from Gson.
        StringBuilder samples = new StringBuilder("[[],[143,1800,143,1800],[-0,0,-0.0,0.0],"
                + "[\"2.5\",3.0e-4,1E+4,-1e-50],[3.0e-4,1E+4,-1e-50],"
                + "[0.1234567890123456789012345678901234,0,143,1800]");
        Random random = new Random(0x4f5054L);
        for (int i = 0; i < 512; i++) {
            samples.append(",\n [").append(random.nextFloat()).append(",\t")
                    .append(random.nextInt(1000)).append(", 143, -0, 0.875, ")
                    .append(Float.toString(Math.scalb(random.nextFloat(), random.nextInt(240) - 120)))
                    .append(" ]");
        }
        String document = samples.append(",[1800,143], \"[end]\",42]").toString();
        int checks = 0;
        try {
            for (int chunk : new int[]{1, 7, 37, 16_384}) checks += compare(document, chunk);
            for (String bad : new String[]{"[1,]", "[--1]", "[01]", "[.5]", "[1.]", "[1e]",
                    "[1 2]", "[\"NaN\"]", "[\"Infinity\"]", "[1e100]", "[1,2,3,4]", "[1", "[true]"}) {
                try (var rows = new OpticalRows(new StringReader(bad)); var reader = new JsonReader(rows)) {
                    rows.readRow(reader, new float[3]);
                    throw new AssertionError("Malformed optical row accepted: " + bad);
                } catch (IOException | NumberFormatException | IllegalStateException expected) {
                    checks++;
                }
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return checks;
    }

    private static int compare(String document, int chunk) throws IOException {
        var source = new StringReader(document) {
            @Override public int read(char[] dst, int off, int length) throws IOException {
                return super.read(dst, off, Math.min(length, chunk));
            }
        };
        try (var expected = new JsonReader(new StringReader(document));
             var rows = new OpticalRows(source); var actual = new JsonReader(rows)) {
            expected.beginArray();
            actual.beginArray();
            float[] row = new float[6];
            int count = 0;
            while (expected.peek() == JsonToken.BEGIN_ARRAY) {
                expected.beginArray();
                int length = rows.readRow(actual, row);
                int i = 0;
                while (expected.hasNext()) {
                    float number = Float.parseFloat(expected.nextString());
                    if (i >= length || Float.floatToRawIntBits(number) != Float.floatToRawIntBits(row[i++])) {
                        throw new AssertionError("Optical sample changed at " + expected.getPath());
                    }
                    count++;
                }
                expected.endArray();
                if (i != length) throw new AssertionError("Optical row length changed");
            }
            if (!expected.nextString().equals(actual.nextString()) || expected.nextInt() != actual.nextInt()) {
                throw new AssertionError("Reader desynchronized after last row");
            }
            expected.endArray();
            actual.endArray();
            if (actual.peek() != JsonToken.END_DOCUMENT) throw new AssertionError("Trailing data");
            return count;
        }
    }
}
