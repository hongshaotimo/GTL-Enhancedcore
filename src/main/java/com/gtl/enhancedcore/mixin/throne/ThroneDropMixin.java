package com.gtl.enhancedcore.mixin.throne;

import com.gtl.enhancedcore.common.structure.ThroneReward;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Merging with a nearby ordinary chest could otherwise destroy the ritual's pickup identity. */
@Mixin(ItemEntity.class)
abstract class ThroneDropMixin {
    @Inject(method = "isMergable", at = @At("HEAD"), cancellable = true)
    private void enhancedcore$keepRewardSeparate(CallbackInfoReturnable<Boolean> cir) {
        if (ThroneReward.marked((ItemEntity) (Object) this)) cir.setReturnValue(false);
    }
}
