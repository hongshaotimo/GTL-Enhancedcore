package com.gtl.enhancedcore.mixin.materialtrace;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.crafting.execution.CraftingCpuLogic;
import com.gtl.enhancedcore.common.materialtrace.MaterialEvents;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.TransfiniteCraftingLogic;
import org.spongepowered.asm.mixin.*;

@Mixin(value = {CraftingCpuLogic.class, TransfiniteCraftingLogic.class}, remap = false, priority = 650)
abstract class CpuSubmitMixin {
    @Shadow(remap = false) public abstract ICraftingLink getLastLink();
    @WrapMethod(method = "trySubmitJob")
    private ICraftingSubmitResult material$commit(IGrid grid, ICraftingPlan plan, IActionSource src,
                                                  ICraftingRequester requester, Operation<ICraftingSubmitResult> original) {
        try (var scope = MaterialEvents.cpu(grid)) {
            var result = original.call(grid, plan, src, requester);
            if (scope != null) {
                try { if (result.successful()) scope.commit(getLastLink()); }
                catch (RuntimeException ignored) { /* The submit result always belongs to AE. */ }
            }
            return result;
        }
    }
}
