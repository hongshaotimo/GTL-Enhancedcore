package com.gtl.enhancedcore.mixin.ftbchunks.client;

import com.gtl.enhancedcore.client.performance.map.PackedMapImage;
import com.gtl.enhancedcore.client.performance.map.MapRasterWorkers;
import dev.ftb.mods.ftbchunks.client.FTBChunksClient;
import dev.ftb.mods.ftbchunks.client.map.MapChunk;
import dev.ftb.mods.ftbchunks.client.map.MapRegionData;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Collection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.gen.Invoker;

/** FTB Chunks 2001.3.8: finish pixel conversion off the client thread, in save order. */
@Mixin(value = MapRegionData.class, remap = false)
public abstract class MapRegionPackedImageMixin {
    @Unique private static BufferedImage[] enhanced$writeImages; // Only accessed by MAP_EXECUTOR.
    @Shadow @Final public dev.ftb.mods.ftbchunks.client.map.MapRegion region;
    @Shadow @Final public short[] height;
    @Shadow @Final public short[] waterLightAndBiome;
    @Shadow @Final public int[] foliage;
    @Shadow @Final public int[] grass;
    @Shadow @Final public int[] water;

    @Invoker("writeData")
    protected abstract void enhanced$writeData(Collection<MapChunk> modified, BufferedImage data,
            BufferedImage foliageImage, BufferedImage grassImage, BufferedImage waterImage, BufferedImage blocksImage)
            throws IOException;

    @Inject(method = "write()V", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhanced$parallelMapRaster(CallbackInfo ci) {
        Collection<MapChunk> modified;
        synchronized (region.dimension.getManager().lock) {
            modified = region.getModifiedChunks();
        }
        if (modified.isEmpty()) {
            ci.cancel();
            return;
        }

        short[] heights = java.util.Arrays.copyOf(height, height.length), light = java.util.Arrays.copyOf(waterLightAndBiome, waterLightAndBiome.length);
        int[] leaves = java.util.Arrays.copyOf(foliage, foliage.length), grassColors = java.util.Arrays.copyOf(grass, grass.length), waterColors = java.util.Arrays.copyOf(water, water.length);
        FTBChunksClient.MAP_EXECUTOR.execute(() -> {
            try {
                if (enhanced$writeImages == null) {
                    enhanced$writeImages = new BufferedImage[5];
                    enhanced$writeImages[0] = PackedMapImage.create(512, 512, BufferedImage.TYPE_INT_ARGB);
                    for (int i = 1; i < 5; i++)
                        enhanced$writeImages[i] = PackedMapImage.create(512, 512, BufferedImage.TYPE_INT_RGB);
                }
                var images = enhanced$writeImages;
                MapRasterWorkers.populate(heights, light, leaves, grassColors, waterColors, images);
                enhanced$writeData(modified, images[0], images[1], images[2], images[3], images[4]);
            } catch (Exception error) {
                System.getLogger("FTB Chunks").log(System.Logger.Level.ERROR,
                        "Failed saving map region " + region, error);
                error.printStackTrace();
            }
        });
        ci.cancel();
    }
}
