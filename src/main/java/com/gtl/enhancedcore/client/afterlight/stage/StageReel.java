package com.gtl.enhancedcore.client.afterlight.stage;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Centre shutter samples from the original 30 fps camera export, in model coordinates. */
final class StageReel {
    private static final String PATH = "assets/gtl_enhancedcore/afterlight/stage/";
    static final int WIDTH = 480, HEIGHT = 204;
    final Shot[] shots = new Shot[16];
    final byte[] textures, materials, morning;
    final String screen, sky, faces, metal, resolve;

    static InputStream resource(String path) throws IOException {
        InputStream input = StageReel.class.getResourceAsStream("/" + path);
        if (input == null) throw new IOException("Missing Afterlight resource " + path);
        return input;
    }

    private static String source(String file) throws IOException {
        try (var input = resource(PATH + file)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    StageReel() throws IOException {
        try (var file = resource(PATH + "reel.bin.gz");
             var input = new DataInputStream(new GZIPInputStream(file, 65536))) {
            if (input.readInt() != 0x41535432) throw new IOException("Invalid AST2 reel");
            textures = new byte[16 * 16 * 4 * input.readUnsignedByte()];
            materials = new byte[7 * input.readUnsignedByte()];
            input.readFully(materials);
            input.readFully(textures);
            int next = AfterlightStage.FIRST;
            for (int i = 0; i < shots.length; i++) {
                Shot shot = shots[i] = new Shot(input);
                if (shot.index != 8 + i || shot.start != next) throw new IOException("Stage cut " + i);
                next += shot.length;
            }
            morning = new byte[WIDTH * HEIGHT * 3];
            input.readFully(morning);
            if (next != AfterlightStage.END || input.read() != -1) throw new IOException("Invalid stage duration");
        }
        screen = source("screen.vsh");
        sky = source("sky.fsh");
        faces = source("shell.vsh");
        metal = source("shell.fsh");
        resolve = source("resolve.fsh");
    }

    static final class Shot {
        final int index, start, length, x, y, z, cells;
        final float time, rate, light, dusk;
        final boolean direct;
        final String pattern;
        final byte[] palette = new byte[256];
        final int[] exceptions;
        final float[] lens;
        final Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
        final Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);

        Shot(DataInputStream in) throws IOException {
            index = in.readUnsignedShort();
            start = in.readUnsignedShort();
            length = in.readUnsignedShort();
            x = in.readUnsignedShort();
            y = in.readUnsignedShort();
            z = in.readUnsignedShort();
            time = in.readFloat();
            rate = in.readFloat();
            light = in.readFloat();
            direct = in.readBoolean();
            dusk = Math.clamp((in.readUnsignedShort() - 10800) / 1500f, 0f, 1f);
            cells = in.readInt();
            pattern = in.readUTF();
            if (length == 0 || length > 180 || cells <= 0 || cells > 400000 ||
                    !pattern.startsWith("data/gtl_enhancedcore/structures/") || pattern.contains(".."))
                throw new IOException("Invalid Afterlight shot " + index);
            in.readFully(palette);
            exceptions = new int[in.readUnsignedShort()];
            for (int i = 0; i < exceptions.length; i++) {
                int at = in.readInt(), material = in.readUnsignedByte();
                if (at < 0 || at >= 1 << 25 || material > 127) throw new IOException("Invalid display mask");
                exceptions[i] = (at << 7) | material;
            }
            lens = new float[length * 8];
            var eye = new Vector3f();
            for (int i = 0; i < lens.length; i += 8) {
                for (int k = i; k < i + 8; k++) lens[k] = in.readFloat();
                eye.set(lens[i], lens[i + 1], lens[i + 2]);
                min.min(eye);
                max.max(eye);
            }
        }

        double animation(int local) {
            return time + (3 * local + 1) * (double) rate;
        }

        void camera(int local, Matrix4f view, Matrix4f projection) {
            int i = 8 * local;
            view.rotationZ((float) Math.toRadians(lens[i + 7])).lookAt(
                    lens[i], lens[i + 1], lens[i + 2], lens[i + 3], lens[i + 4], lens[i + 5], 0, 1, 0);
            projection.setPerspective((float) Math.toRadians(lens[i + 6]), 40f / 17f, .10f, 1200f);
        }
    }
}
