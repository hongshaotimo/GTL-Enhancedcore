package com.gtl.enhancedcore.mixin.gtceu.client;

import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gtl.enhancedcore.client.renderer.machine.UhvMachineRenderer;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MetaMachineBlockEntity.class, remap = false)
public abstract class UhvMachineBoundsMixin {
    @Inject(method = "getRenderBoundingBox", at = @At("RETURN"), require = 1, allow = 3, cancellable = true)
    private void enhancedcore$uhvAttachmentBounds(CallbackInfoReturnable<AABB> cir) {
        AABB original = cir.getReturnValue();
        if (original == null) return;
        var expanded = UhvMachineRenderer.bounds((MetaMachineBlockEntity) (Object) this, original);
        if (expanded != original) cir.setReturnValue(expanded);
    }
}
