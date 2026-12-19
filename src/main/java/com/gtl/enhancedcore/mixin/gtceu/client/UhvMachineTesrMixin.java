package com.gtl.enhancedcore.mixin.gtceu.client;

import com.gregtechceu.gtceu.client.renderer.GTRendererProvider;
import com.gtl.enhancedcore.client.renderer.machine.UhvMachineRenderer;
import com.lowdragmc.lowdraglib.client.renderer.ATESRRendererProvider;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep GTCEu and ADD rendering, including overlays and covers, ahead of the optional equipment. */
@Mixin(value = ATESRRendererProvider.class, remap = false)
public abstract class UhvMachineTesrMixin {
    @Inject(method = "hasRenderer", at = @At("RETURN"), cancellable = true, require = 1)
    private void enhanced$hasUhvAttachment(BlockEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && (Object)this instanceof GTRendererProvider && UhvMachineRenderer.tracks(entity))
            cir.setReturnValue(true);
    }

    @Inject(method = {"shouldRenderOffScreen", "m_5932_"}, at = @At("RETURN"), cancellable = true, require = 1)
    private void enhanced$uhvBounds(BlockEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && (Object)this instanceof GTRendererProvider && UhvMachineRenderer.tracks(entity))
            cir.setReturnValue(true);
    }

    @Inject(method = {"shouldRender", "m_142756_"}, at = @At("RETURN"), cancellable = true, require = 1)
    private void enhanced$uhvRange(BlockEntity entity, Vec3 viewer, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && (Object)this instanceof GTRendererProvider && UhvMachineRenderer.inRange(entity,viewer))
            cir.setReturnValue(true);
    }

    @Inject(method = {"render", "m_6922_"}, at = @At("TAIL"), require = 1)
    private void enhanced$drawUhvAttachment(BlockEntity entity, float partial, PoseStack pose,
                                             MultiBufferSource buffers, int light, int overlay, CallbackInfo ci) {
        if ((Object)this instanceof GTRendererProvider)
            UhvMachineRenderer.world(entity,partial,pose,buffers,light,overlay);
    }
}
