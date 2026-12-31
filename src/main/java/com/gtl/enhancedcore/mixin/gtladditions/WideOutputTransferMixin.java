package com.gtl.enhancedcore.mixin.gtladditions;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.integration.ae2.WidePendingOutputs;
import com.gtladd.gtladditions.utils.wideBuffer.WideBufferTools;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.gtlcore.gtlcore.utils.datastructure.Int128;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = WideBufferTools.class, remap = false)
public abstract class WideOutputTransferMixin {
    @Inject(method = "flushToNetwork", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void enhancedcore$resumeOutput(Object2ObjectOpenHashMap<AEKey, Int128> pending, IGrid grid,
            IActionSource source, int maxOperations, CallbackInfoReturnable<Boolean> cir) {
        if (pending instanceof WidePendingOutputs outputs) {
            int limit = WideBufferTools.INSTANCE.clampOutputTransferLimit(maxOperations);
            cir.setReturnValue(outputs.flush(grid, source, limit));
        }
    }
}
