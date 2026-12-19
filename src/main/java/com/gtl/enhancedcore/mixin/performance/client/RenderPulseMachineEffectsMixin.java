package com.gtl.enhancedcore.mixin.performance.client;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gtl.enhancedcore.client.renderer.MachineShaders;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** A global machine renderer owns its effect centre, bounds and range. The controller block
 * alone is not a conservative proxy for distance, frustum or depth-buffer visibility. */
@Pseudo
@Mixin(targets = "com.renderpulse.client.BerCullingHelper", remap = false)
public abstract class RenderPulseMachineEffectsMixin {
    @ModifyExpressionValue(method = {"evaluate", "getSmoothFadeScale"}, at = @At(value = "FIELD",
            target = "Lcom/renderpulse/client/BerCullingHelper;cachedMaster:Z"), require = 2, allow = 2)
    private static <T extends BlockEntity> boolean enhancedcore$nativeRange(boolean enabled, T entity,
            BlockEntityRenderer<T> renderer) {
        return enabled && !enhancedcore$globalMachine(entity, renderer);
    }

    // RenderPulse also performs a separate Hi-Z test after evaluate() returned RENDER_FULL.
    @ModifyReturnValue(method = "isNeverCull", at = @At("RETURN"), require = 1)
    private static <T extends BlockEntity> boolean enhancedcore$nativeOcclusion(boolean exempt, T entity) {
        return exempt || entity instanceof IMachineBlockEntity && enhancedcore$globalMachine(entity,
                Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity));
    }

    @Unique
    private static <T extends BlockEntity> boolean enhancedcore$globalMachine(T entity, BlockEntityRenderer<T> renderer) {
        return entity instanceof IMachineBlockEntity && renderer != null && renderer.shouldRenderOffScreen(entity)
                && !MachineShaders.shadow();
    }
}
