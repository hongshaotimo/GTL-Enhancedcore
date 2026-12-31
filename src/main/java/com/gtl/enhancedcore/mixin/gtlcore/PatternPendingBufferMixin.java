package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.integration.ae2.PendingLongOutputs;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEMolecularAssemblerIOPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Only the outer machine's refund buffer. Per-slot input inventories remain unchanged. */
@Mixin(value = {MEPatternBufferPartMachineBase.class, MEMolecularAssemblerIOPartMachine.class}, remap = false)
public abstract class PatternPendingBufferMixin {
    @Redirect(method = "<init>", at = @At(value = "NEW",
            target = "()Lit/unimi/dsi/fastutil/objects/Object2LongOpenHashMap;"), require = 1, allow = 1)
    private Object2LongOpenHashMap<AEKey> enhancedcore$pendingRefundBuffer() {
        return new PendingLongOutputs();
    }
}
