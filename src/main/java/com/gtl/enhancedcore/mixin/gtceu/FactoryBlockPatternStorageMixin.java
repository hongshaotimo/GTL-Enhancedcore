package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gtl.enhancedcore.common.structure.ResourcePatternBuilder;
import com.gtl.enhancedcore.common.structure.ResourcePatternRows;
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
public abstract class FactoryBlockPatternStorageMixin implements ResourcePatternBuilder {
    @Shadow @Final private List<String[]> depth;
    @Shadow @Final private List<int[]> aisleRepetitions;
    @Shadow @Final private Map<Character, TraceabilityPredicate> symbolMap;
    @Shadow @Final private RelativeDirection[] structureDir;
    @Unique private boolean enhanced$resourceRows;

    @Override
    public void enhanced$shareResourceRows() {
        enhanced$resourceRows = true;
    }

    @Inject(method = "build", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lcom/gregtechceu/gtceu/api/pattern/FactoryBlockPattern;checkMissingPredicates()V"),
            cancellable = true, require = 1)
    private void enhanced$buildSharedRows(CallbackInfoReturnable<BlockPattern> cir) {
        if (enhanced$resourceRows) cir.setReturnValue(ResourcePatternRows.build(depth, symbolMap, structureDir,
                aisleRepetitions.toArray(int[][]::new)));
    }
}
