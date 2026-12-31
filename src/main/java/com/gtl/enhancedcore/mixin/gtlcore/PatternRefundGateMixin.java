package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvCancellation;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import com.lowdragmc.lowdraglib.gui.util.ClickData;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ADD handles the same button in its own override, without calling Core. */
@Mixin(value = {MEPatternBufferPartMachineBase.class, MESuperPatternBufferPartMachine.class}, remap = false)
public abstract class PatternRefundGateMixin {
    @Inject(method = "refundAll", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void enhancedcore$protectRefund(ClickData click, CallbackInfo ci) {
        var buffer = (MEPatternBufferPartMachineBase) (Object) this;
        var state = IvBuffers.state(buffer);
        if (state == null || state.healthy() && state.jobs.isEmpty()) return;
        if (!click.isRemote) IvCancellation.cancel(buffer, -1);
        ci.cancel();
    }
}
