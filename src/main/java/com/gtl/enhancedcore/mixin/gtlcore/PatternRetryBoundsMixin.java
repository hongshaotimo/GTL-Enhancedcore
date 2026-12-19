package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import it.unimi.dsi.fastutil.longs.LongSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Bound the synchronous cost of registering a repair listener after a block breaks. Core
 * already uses a chunk/bounds watch for variable patterns. It may wake on an extra change,
 * but always checks the real pattern before forming, including on the server thread. */
@Mixin(targets = "org.gtlcore.gtlcore.api.pattern.PatternRetryBounds", remap = false)
public abstract class PatternRetryBoundsMixin {
    @Inject(method = "fixedPositions", at = @At("HEAD"), cancellable = true, require = 1)
    private static void enhancedcore$boundRepairIndex(IMultiController controller, BlockPattern pattern,
            CallbackInfoReturnable<LongSet> result) {
        if (pattern == null) return;
        var cells = ((BlockPatternAccessor) pattern).gtlEnhancedcore$getBlockMatches();
        if (cells.length == 0 || cells[0].length == 0) return;
        long remaining = 131_072L / (controller.hasFrontFacing() ? 1 : 4) / (controller.self().allowFlip() ? 2 : 1);
        long slice = (long) cells[0].length * cells[0][0].length;
        for (int[] repetition : pattern.aisleRepetitions) {
            if (repetition[0] != repetition[1] || slice > remaining / Math.max(1, repetition[1])) {
                result.setReturnValue(null);
                return;
            }
            remaining -= slice * repetition[1];
        }
    }
}
