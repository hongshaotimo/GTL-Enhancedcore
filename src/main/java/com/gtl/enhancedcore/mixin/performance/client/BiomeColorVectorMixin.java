package com.gtl.enhancedcore.mixin.performance.client;

import com.gtl.enhancedcore.client.performance.SkyColorSampling;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Only the vanilla biome samplers. If another renderer replaces either
 * fetcher, leave its conversions alone. */
@Mixin(value = {ClientLevel.class, FogRenderer.class}, priority = 700, remap = false)
public abstract class BiomeColorVectorMixin {
    @WrapOperation(method = {"lambda$getSkyColor$11", "m_194159_", "lambda$setupColor$0", "m_109029_"},
            at = {
                    @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;fromRGB24(I)Lnet/minecraft/world/phys/Vec3;"),
                    @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;m_82501_(I)Lnet/minecraft/world/phys/Vec3;")
            }, require = 0, remap = false)
    private static Vec3 enhancedcore$biomeColor(int rgb, Operation<Vec3> original) {
        return SkyColorSampling.rgb(rgb, original);
    }
}
