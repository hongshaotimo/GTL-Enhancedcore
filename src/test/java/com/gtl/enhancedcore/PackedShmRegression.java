package com.gtl.enhancedcore;

import com.gtl.enhancedcore.common.structure.PackedShm;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;

/** Runtime transport checks independent of the production packer and of OpenGL. */
public final class PackedShmRegression {
    private static final byte[] HEADER = {'S', 'H', 'M', '1'};
    private static final byte[] RAW = {0, 0, 4, 'S', 'H', 'M', '1'};
    private static final byte[] EOF = {(byte)255};

    private static byte[] gzip(boolean pack, byte[]... chunks) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            if (pack) out.writeInt(0x53485031);
            for (var chunk : chunks) out.write(chunk);
        }
        return bytes.toByteArray();
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Packed SHM1 transport");
    }

    private static void reject(byte[]... chunks) throws IOException {
        try (var in = PackedShm.open(new ByteArrayInputStream(gzip(true, chunks)))) {
            in.readAllBytes();
            throw new AssertionError("Malformed SHP1 accepted");
        } catch (IOException expected) { /* checked format failure */ }
    }

    public static int run() throws IOException {
        for (var magic : new byte[][]{HEADER, {'C', 'T', 'V', '1'}}) {
            try (var in = PackedShm.open(new ByteArrayInputStream(gzip(false, magic)))) {
                check(Arrays.equals(magic, in.readAllBytes()));
            }
        }
        // Three indices, byte-plane layout, zigzag delta: 1 -> 0 -> -1 (preserve every bit).
        byte[] indices = {1, 0, 3, 0, 3, 2, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0};
        var resource = gzip(true, RAW, indices, RAW, EOF);
        for (int skip = 0; skip <= 12; ++skip) {
            try (var in = PackedShm.open(new ByteArrayInputStream(resource))) {
                check(in.readInt() == 0x53484d31);
                in.skipNBytes(skip);
                byte[] expected = {1, 0, 0, 0, 0, 0, 0, 0, -1, -1, -1, -1};
                check(Arrays.equals(in.readNBytes(12 - skip), Arrays.copyOfRange(expected, skip, 12)));
                check(in.readInt() == 0x53484d31 && in.read() == -1 && in.read() == -1);
            }
        }
        reject(RAW);
        reject(RAW, EOF, EOF);
        reject(new byte[] {7, 64, 1});
        reject(new byte[] {0, 0, 0});
        reject(new byte[] {1, 0, 1, 0, 4});
        reject(new byte[] {7, 0, 1, 0, 0, 0});
        reject(new byte[] {2, 0, 1});
        return 48;
    }

    public static void main(String[] args) throws IOException {
        System.out.println("Packed SHM1 checks: " + run());
    }
}