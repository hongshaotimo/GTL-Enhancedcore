package com.gtl.enhancedcore.mixin.mc.client;

import com.gtl.enhancedcore.client.renderer.DraconicCaptureClient;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class DraconicCaptureRenderMixin {
    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V"),
            index = 2)
    private boolean enhancedcore$firstPersonCapture(BlockGetter level, Entity entity, boolean detached,
                                                       boolean mirrored, float partialTick) {
        // Camera.setup only uses mirrored when detached; first person needs neither the flip nor the zoom.
        return detached && !DraconicCaptureClient.controlsCamera(entity);
    }

    // The in-world GUI projection is active even in F1; pause and death screens are rendered above it.
    @Inject(method = "render", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/Minecraft;getOverlay()Lnet/minecraft/client/gui/screens/Overlay;"))
    private void enhancedcore$eventHorizon(float partialTick, long time, boolean renderLevel, CallbackInfo ci,
                                           @Local GuiGraphics graphics) {
        if (renderLevel) DraconicCaptureClient.render(graphics, partialTick);
    }
}
