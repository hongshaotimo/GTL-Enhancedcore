package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.integration.ae2.AeExactAccumulator;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import org.gtlcore.gtlcore.integration.ae2.async.AEAccumulator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

@Mixin(value = AEAccumulator.class, remap = false)
public abstract class AeAccumulatorExactMixin {
    @Shadow @Final private ConcurrentHashMap<AEKey, LongAdder> acc;

    @Inject(method = "add", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$addExact(AEKey key, long amount, CallbackInfo ci) {
        AeExactAccumulator.add(acc, key, amount);
        ci.cancel();
    }

    @Inject(method = "drainTo", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$drainExact(Object2LongOpenHashMap<AEKey> destination, CallbackInfo ci) {
        AeExactAccumulator.drain(acc, destination);
        ci.cancel();
    }
}
