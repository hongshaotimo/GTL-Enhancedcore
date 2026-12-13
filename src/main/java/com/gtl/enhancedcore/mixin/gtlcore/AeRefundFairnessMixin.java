package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.integration.ae2.AeFairRefunds;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import org.gtlcore.gtlcore.integration.ae2.AEUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = AEUtils.class, remap = false)
public abstract class AeRefundFairnessMixin {
    @Inject(method = "reFunds", at = @At("HEAD"), cancellable = true, require = 1)
    private static <T extends AEKey> void enhancedcore$refundFairly(Object2LongMap<T> buffer, IGrid grid,
                                                                    IActionSource source, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(AeFairRefunds.refund(buffer, grid, source));
    }
}
