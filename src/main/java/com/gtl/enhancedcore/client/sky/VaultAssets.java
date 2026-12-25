package com.gtl.enhancedcore.client.sky;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** Snapshot built on the resource worker. Released as soon as all buffers are on the GPU. */
record VaultAssets(OrbitalDocks.Scene docks, byte[] weather, byte[] density, Map<String, String> shaders) {
    interface Source {
        InputStream open(String path) throws IOException;
    }

    static VaultAssets prepare(Source source, int quality) {
        try {
            var layers = new StringBuilder();
            for (var layer : com.gtl.enhancedcore.common.config.SkyConfig.Layer.values())
                layers.append("#define LAYER_").append(layer.name()).append(' ').append(layer.bit).append('\n');
            String common = SkyCalendar.defines() + SkyLineage.defines() + layers + read(source, "shared.glsl");
            String optics = read(source, "phenomena.glsl") + "\n" + read(source, "outbursts.glsl");
            String motion = read(source, "voyages.glsl");
            String orbits = read(source, "civilizations.glsl");
            String twilight = read(source, "twilight.glsl");
            String finale = read(source, "wonders.glsl");
            String geometry = read(source, "defense.glsl");
            String contact = read(source, "intercept.glsl");
            var shaders = new HashMap<String, String>();
            for (var file :
                    new String[] {"canvas.vsh", "sidereal.vsh", "air.fsh", "sidereal.fsh", "clouds.fsh", "shipyard.vsh", "shipyard.fsh",
                            "bolide.vsh", "bolide.fsh"}) {
                shaders.put(file, read(source, file).replace("#include \"shared.glsl\"", common)
                        .replace("#include \"phenomena.glsl\"", optics)
                        .replace("#include \"defense.glsl\"", geometry)
                        .replace("#include \"intercept.glsl\"", contact)
                        .replace("#include \"voyages.glsl\"", motion)
                        .replace("#include \"civilizations.glsl\"", orbits)
                        .replace("#include \"twilight.glsl\"", twilight)
                        .replace("#include \"wonders.glsl\"", finale));
            }
            return new VaultAssets(OrbitalDocks.bake(quality), field(source, "weather", 512 * 512 * 4),
                    field(source, "condensation", 128 * 128 * 128 * 2), Map.copyOf(shaders));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Source source, String file) throws IOException {
        try (var stream = source.open(file)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static byte[] field(Source source, String name, int bytes) throws IOException {
        try (var stream = source.open(name + ".dat.gz"); var data = new GZIPInputStream(stream)) {
            byte[] values = new byte[bytes];
            if (data.readNBytes(values, 0, bytes) != bytes || data.read() != -1) {
                throw new IOException("Invalid sky density field " + name);
            }
            return values;
        }
    }
}
