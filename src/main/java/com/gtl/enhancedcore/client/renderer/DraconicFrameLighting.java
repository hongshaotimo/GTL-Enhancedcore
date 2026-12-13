package com.gtl.enhancedcore.client.renderer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;

/** Low-resolution local block/sky light for the otherwise static, 122-block-wide mesh. */
final class DraconicFrameLighting implements AutoCloseable {
    static final int SIDE = 17, STEP = 8;
    private static final int HALF = SIDE / 2 * STEP;
    private DynamicTexture atlas;
    private long sampledAt = Long.MIN_VALUE;
    private BlockPos sampledOrigin;

    int texture(ClientLevel level, BlockPos origin) {
        long now = level.getGameTime();
        if (atlas == null) atlas = new DynamicTexture(SIDE * SIDE, SIDE, false);
        if (!origin.equals(sampledOrigin) || now - sampledAt >= 12) {
            var pixels = atlas.getPixels();
            var pos = new BlockPos.MutableBlockPos();
            var engine = level.getLightEngine();
            var sky = engine.getLayerListener(LightLayer.SKY);
            var block = engine.getLayerListener(LightLayer.BLOCK);
            int openSky = level.dimensionType().hasSkyLight() ? 255 : 0;
            for (int z = 0; z < SIDE; z++) for (int x = 0; x < SIDE; x++) {
                int wx = origin.getX() - HALF + x * STEP, wz = origin.getZ() - HALF + z * STEP;
                boolean loaded = level.hasChunk(SectionPos.blockToSectionCoord(wx), SectionPos.blockToSectionCoord(wz));
                for (int y = 0; y < SIDE; y++) {
                    pos.set(wx, origin.getY() - HALF + y * STEP, wz);
                    int r = loaded ? 17 * block.getLightValue(pos) : 0;
                    int g = loaded ? 17 * sky.getLightValue(pos) : openSky;
                    pixels.setPixelRGBA(y * SIDE + x, z, 0xff000000 | g << 8 | r);
                }
            }
            atlas.upload();
            atlas.setFilter(true, false);
            sampledOrigin = origin;
            sampledAt = now;
        }
        return atlas.getId();
    }

    static float skyExposure(ClientLevel level, float partialTick, boolean pack) {
        if (!pack || !level.dimensionType().hasSkyLight() || level.getSkyFlashTime() > 0) return 1;
        // Oculus draws this geometry after the pack tone map. Do not use the vanilla lightmap's
        // lifted moonlight as daylight there; keep the block-light channel intact in the shader.
        float sky = level.getSkyDarken(partialTick);
        return DraconicPhase.mix(.31F, 1, DraconicPhase.unit((sky - .20F) / .80F));
    }

    @Override
    public void close() {
        if (atlas != null) {
            atlas.close();
            atlas = null;
            sampledOrigin = null;
        }
    }
}
