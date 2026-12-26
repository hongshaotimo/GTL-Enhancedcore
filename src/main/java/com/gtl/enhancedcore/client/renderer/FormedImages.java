package com.gtl.enhancedcore.client.renderer;

import net.minecraft.resources.ResourceLocation;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Private fallback only. A pack overriding one material must never change its identical neighbours. */
final class FormedImages {
    private static final String ROOT = "/data/gtl_enhancedcore/formed-images/";
    private static volatile Map<String, String> index;

    private FormedImages() {}

    /** Render thread: never perform a classpath read or wait for the decoder. */
    static String known(ResourceLocation id) {
        var current = index;
        return current != null && id.getNamespace().equals("gtl_enhancedcore") ? current.get(id.getPath()) : null;
    }

    /** Called on the decoder only, after the public PNG lookup. The dev classpath has no index. */
    static String find(ResourceLocation id) throws IOException {
        if (index == null) index = load();
        return known(id);
    }

    private static Map<String, String> load() throws IOException {
        try (InputStream stream = FormedImages.class.getResourceAsStream(ROOT + "index.tsv")) {
            if (stream == null) return Map.of();
            var names = Pattern.compile("textures/formed/[a-z0-9_]+/[a-z0-9_]+\\.png");
            var blobs = Pattern.compile("[0-9a-f]{64}\\.(webp|png|rle)");
            var result = new HashMap<String, String>();
            var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.US_ASCII));
            for (String line; (line = reader.readLine()) != null;) {
                int tab = line.indexOf('\t');
                if (tab <= 0 || line.length() > 512 || result.size() >= 65536)
                    throw new IOException("Invalid formed image index");
                String path = line.substring(0, tab), file = line.substring(tab + 1);
                if (!names.matcher(path).matches() || !blobs.matcher(file).matches() ||
                        result.putIfAbsent(path, file) != null)
                    throw new IOException("Invalid formed image mapping: " + path);
            }
            return Map.copyOf(result);
        }
    }

    static InputStream open(String file) throws IOException {
        var direct = DecoderArchive.material(ROOT.substring(1) + file);
        if (direct != null) return direct;
        var in = FormedImages.class.getResourceAsStream(ROOT + file);
        if (in == null) throw new FileNotFoundException("Missing formed image " + file);
        return in;
    }
}
