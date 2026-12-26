package com.gtl.enhancedcore.mixin.performance.client;

import com.gtl.enhancedcore.client.performance.SkyColorSampling;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = DimensionSpecialEffects.OverworldEffects.class, priority = 700, remap = false)
public abstract class OverworldFogVectorMixin {
    @WrapOperation(method = {"getBrightnessDependentFogColor", "m_5927_"},
            at = {
                    @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;multiply(DDD)Lnet/minecraft/world/phys/Vec3;"),
                    @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;m_82542_(DDD)Lnet/minecraft/world/phys/Vec3;")
            }, require = 0, remap = false)
    private Vec3 enhancedcore$litColor(Vec3 raw, double red, double green, double blue, Operation<Vec3> original) {
        return SkyColorSampling.multiply(raw, red, green, blue, original);
    }
}
