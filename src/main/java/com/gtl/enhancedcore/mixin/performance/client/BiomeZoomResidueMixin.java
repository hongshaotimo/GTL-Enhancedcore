package com.gtl.enhancedcore.mixin.performance.client;

import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keep the world's seed, all eight distances and the final biome read intact. */
@Mixin(value = BiomeManager.class, priority = 900)
abstract class BiomeZoomResidueMixin {
    @Redirect(
            method = "getFiddle(J)D",
            at = @At(value = "INVOKE", target = "Ljava/lang/Math;floorMod(JI)I", ordinal = 0, remap = false),
            require = 0, expect = 0, allow = 1)
    private static int enhanced$zoomResidue(long shifted, int divisor) {
        // For a positive 2^10 modulus the low bits give the floor remainder, including negative longs.
        return divisor == 1024 ? (int) shifted & 1023 : Math.floorMod(shifted, divisor);
    }
}
