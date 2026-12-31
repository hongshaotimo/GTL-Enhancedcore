package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKey;
import appeng.crafting.CraftingCalculation;
import appeng.crafting.CraftingTreeNode;
import com.gtl.enhancedcore.common.ordertrace.LegacyTrace;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = CraftingTreeNode.class, remap = false)
abstract class LegacyTreeMixin {
    @Shadow @Final private CraftingCalculation job;
    @Shadow @Final private AEKey what;

    @ModifyExpressionValue(method = "buildChildPatterns", at = @At(value = "INVOKE",
            target = "Lappeng/crafting/CraftingTreeProcess;notRecursive(Lappeng/api/crafting/IPatternDetails;)Z"), require = 1)
    private boolean trace$rejected(boolean allowed, @Local IPatternDetails candidate) {
        if (!allowed) LegacyTrace.recursion(job, what, candidate);
        return allowed;
    }
}
