package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gtl.enhancedcore.common.structure.ResourcePatternRows;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = FactoryBlockPattern.class, remap = false)
public abstract class FactoryBlockPatternStorageMixin {
    @Shadow @Final private List<String[]> depth;
    @Shadow @Final private List<int[]> aisleRepetitions;
    @Shadow @Final private Map<Character, TraceabilityPredicate> symbolMap;
    @Shadow @Final private RelativeDirection[] structureDir;

    @Unique private static final char[] enhanced$noNewSymbols = new char[0];
    @Unique private HashSet<String> enhanced$seenRows;

    // GTCEu validates each row before this loop. It only inserts absent symbols in order;
    // where() can replace values, but never removes keys. Leave the first scan unchanged.
    @WrapOperation(method = "aisleRepeatable", at = @At(value = "INVOKE",
            target = "Ljava/lang/String;toCharArray()[C"), require = 1, allow = 1)
    private char[] enhanced$scanSymbolsOnce(String row, Operation<char[]> original) {
        if (row.length() < 32) return original.call(row);
        if (enhanced$seenRows == null) enhanced$seenRows = new HashSet<>();
        return enhanced$seenRows.add(row) ? original.call(row) : enhanced$noNewSymbols;
    }

    // A builder may outlive a build, including a failed validation. Appended rows can
    // safely rescan already-bound symbols after the index is released.
    @Inject(method = "build", at = @At("HEAD"), require = 1)
    private void enhanced$forgetRows(CallbackInfoReturnable<BlockPattern> cir) {
        enhanced$seenRows = null;
    }

    @Inject(method = "build", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lcom/gregtechceu/gtceu/api/pattern/FactoryBlockPattern;checkMissingPredicates()V"),
            cancellable = true, require = 1)
    private void enhanced$buildSharedRows(CallbackInfoReturnable<BlockPattern> cir) {
        // Only the validated row compilation changes. The outer GTLCore group wrapper still runs.
        cir.setReturnValue(ResourcePatternRows.build(depth, symbolMap, structureDir,
                aisleRepetitions.toArray(int[][]::new)));
    }
}
