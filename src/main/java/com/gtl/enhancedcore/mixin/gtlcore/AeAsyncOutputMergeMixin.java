package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.integration.ae2.AeExactOutputBuffer;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEExtendedAsyncOutputPartMachine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Queue;

@Mixin(value = MEExtendedAsyncOutputPartMachine.class, remap = false)
public abstract class AeAsyncOutputMergeMixin {
    @Shadow @Final private Queue<Object2LongOpenHashMap<AEKey>> pendingQueue;

    @Inject(method = "mergeFromPendingData", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$mergeExact(CallbackInfoReturnable<Boolean> cir) {
        var machine = (MEExtendedAsyncOutputPartMachine)(Object)this;
        var buffer = (AeExactOutputBuffer)machine.getBuffer();
        boolean changed = false;
        Object2LongOpenHashMap<AEKey> batch;
        while ((batch = pendingQueue.poll()) != null) {
            if (!batch.isEmpty()) {
                buffer.mergeBatch(batch);
                changed = true;
            }
        }
        cir.setReturnValue(changed);
    }
}
