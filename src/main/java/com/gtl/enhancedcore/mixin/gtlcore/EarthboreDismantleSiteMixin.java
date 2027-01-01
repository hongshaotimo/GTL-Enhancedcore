// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.common.structure.EarthboreSiteCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = {AdvancedBlockPattern.class},
    remap = false
)
public abstract class EarthboreDismantleSiteMixin {
    @WrapOperation(
        method = {"dismantleMultiblock"},
        at = {@At(
            value = "INVOKE",
            target = "Lorg/gtlcore/gtlcore/api/pattern/AdvancedBlockPattern;isBlockValid(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lcom/gregtechceu/gtceu/api/pattern/TraceabilityPredicate;Lcom/gregtechceu/gtceu/api/pattern/MultiblockState;)Z"
        )},
        require = 1,
        allow = 1
    )
    private boolean enhancedcore$preserveSurveyedCell(
        AdvancedBlockPattern pattern, BlockState state, BlockPos pos, TraceabilityPredicate binding, MultiblockState context, Operation<Boolean> original
    ) {
        return !EarthboreSiteCondition.isSite(binding) && (Boolean)original.call(new Object[]{pattern, state, pos, binding, context});
    }
}
