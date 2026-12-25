package com.gtl.enhancedcore.mixin.client;

import com.gtl.enhancedcore.client.sky.CivilSky;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Leave Forge dimension hooks, fog setup, blindness, and submerged cameras to Minecraft.
 * This anchor precedes the vanilla sky disc but follows the return paths for obstructed views.
 */
@Mixin(LevelRenderer.class)
abstract class CivilSkyMixin {
    @Inject(method = "renderSky",
            at = @At(value = "INVOKE", ordinal = 0,
                    target =
                            "Lnet/minecraft/client/renderer/DimensionSpecialEffects;skyType()Lnet/minecraft/client/renderer/DimensionSpecialEffects$SkyType;")
            ,
            cancellable = true)
    private void gtl$sky(PoseStack pose, Matrix4f projection, float partial, Camera camera, boolean foggy, Runnable fog,
            CallbackInfo ci) {
        if (CivilSky.draw(pose.last().pose(), projection, partial, camera)) ci.cancel();
    }

    // BSL and both Derivative builds can still sample the original textured moon.
    @ModifyArg(method = "renderSky",
            at = @At(value = "INVOKE", remap = false,
                    target =
                            "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderTexture(ILnet/minecraft/resources/ResourceLocation;)V")
            ,
            index = 1, require = 0)
    private ResourceLocation gtl$celestialDisc(ResourceLocation original) {
        return CivilSky.disc(original);
    }

    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void gtl$clouds(CallbackInfo ci) {
        if (CivilSky.replacesClouds()) ci.cancel();
    }
}
