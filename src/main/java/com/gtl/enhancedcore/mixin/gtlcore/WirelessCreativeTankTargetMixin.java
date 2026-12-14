package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.common.machine.storage.CreativeTankMachine;
import net.minecraft.resources.ResourceLocation;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessAeNetworkRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = WirelessAeNetworkRuntime.class, remap = false)
public abstract class WirelessCreativeTankTargetMixin {
    @Inject(method = "isWirelessMeTargetObject", at = @At("HEAD"), cancellable = true)
    private static void enhancedcore$allowCreativeTank(Object target, ResourceLocation id,
                                                         CallbackInfoReturnable<Boolean> cir) {
        if (target instanceof CreativeTankMachine) cir.setReturnValue(true);
    }
}
