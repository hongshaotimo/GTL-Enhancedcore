package com.gtl.enhancedcore.client.performance.bloom;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraftforge.resource.ResourcePackLoader;

/** GTCEu 1.4.4 includes a zero-byte storage texture alongside its real block texture. */
public final class RubberPlanksAlias {
    private static final ResourceLocation ORIGINAL = new ResourceLocation("gtceu", "block/storage/rubber_planks");
    private static final ResourceLocation ALIAS = new ResourceLocation("gtceu",
            "block/gtlbloom_pbr_alias/block/storage/rubber_planks");
    private static final ResourceLocation PNG = new ResourceLocation("gtceu", "textures/block/storage/rubber_planks.png");

    private RubberPlanksAlias() {}

    public static Resource guard(ResourceLocation original, ResourceLocation sprite, Resource selected) {
        if (!ORIGINAL.equals(original) || !ALIAS.equals(sprite)) return selected;
        return new Resource(selected.source(), () -> open(selected.open(), RubberPlanksAlias::packaged), selected::metadata);
    }

    // Probe the actual stream only when the sprite is read. A new lookup could select a different pack.
    static InputStream open(InputStream selected, IoSupplier<InputStream> fallback) throws IOException {
        var stream = new PushbackInputStream(selected);
        try {
            int first = stream.read();
            if (first != -1) {
                stream.unread(first);
                return stream;
            }
        } catch (IOException | RuntimeException | Error failure) {
            // Until a stream is returned the sprite loader cannot close it. Preserve any suppressed close error.
            try (stream) {
                throw failure;
            }
        }
        stream.close();
        return fallback.get();
    }

    private static InputStream packaged() throws IOException {
        // Forge resolves this pack against our own mod file, never the merged resource manager.
        InputStream stream = ResourcePackLoader.getPackFor(GTLEnhancedcore.MOD_ID)
                .map(pack -> pack.getResource(PackType.CLIENT_RESOURCES, PNG))
                .orElseThrow(() -> new FileNotFoundException(GTLEnhancedcore.MOD_ID + ": " + PNG))
                .get();
        GTLEnhancedcore.LOGGER.debug("Using bundled rubber_planks PNG for the empty GTLCore emissive alias");
        return stream;
    }
}
