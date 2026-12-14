package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.integration.ae2.AeExactOutputBuffer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.longs.LongBinaryOperator;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Replace only the committed item and fluid output merges in the synchronous hatch. */
@Mixin(targets = {
        "org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEExtendedOutputPartMachine$1",
        "org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEExtendedOutputPartMachine$2"
}, remap = false)
public abstract class AeSyncOutputMergeMixin {
    @WrapOperation(method = "meHandleRecipeOutputInner(Ljava/util/List;Z)Ljava/util/List;",
            at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/objects/Object2LongOpenHashMap;mergeLong"
                    + "(Ljava/lang/Object;JLit/unimi/dsi/fastutil/longs/LongBinaryOperator;)J"),
            require = 1, allow = 1)
    private long enhancedcore$mergeExact(Object2LongOpenHashMap<AEKey> buffer, Object key, long amount,
                                         LongBinaryOperator operator, Operation<Long> original) {
        var exact = (AeExactOutputBuffer)buffer;
        exact.addAmount((AEKey)key, amount);
        return exact.getLong(key);
    }
}
