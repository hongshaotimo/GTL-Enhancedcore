
package com.gtl.enhancedcore.mixin.performance.client;

import com.gtl.enhancedcore.client.performance.SkyColorSampling;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.util.CubicSampler;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CubicSampler.class, priority = 700, remap = false)
public abstract class SkyColorSamplingMixin {
    @Shadow(aliases = "f_130036_", remap = false) @Final
    private static double[] GAUSSIAN_SAMPLE_KERNEL;

    @Inject(method = {"gaussianSampleVec3", "m_130038_"}, at = @At("HEAD"),
            cancellable = true, require = 1, remap = false)
    private static void enhancedcore$skyAndFog(Vec3 position, CubicSampler.Vec3Fetcher fetcher,
                                               CallbackInfoReturnable<Vec3> result) {
        // Other samplers can provide custom Vec3 subclasses or their own interpolation.
        Class<?> caller = fetcher.getClass().getNestHost();
        if (caller == ClientLevel.class) {
            result.setReturnValue(SkyColorSampling.sample(position, fetcher, GAUSSIAN_SAMPLE_KERNEL));
        } else if (caller == FogRenderer.class) {
            var level = Minecraft.getInstance().level;
            boolean vanilla = level != null && level.effects().getClass() == DimensionSpecialEffects.OverworldEffects.class;
            result.setReturnValue(vanilla
                    ? SkyColorSampling.sample(position, fetcher, GAUSSIAN_SAMPLE_KERNEL)
                    : SkyColorSampling.accumulate(position, fetcher, GAUSSIAN_SAMPLE_KERNEL));
        }
    }
}
