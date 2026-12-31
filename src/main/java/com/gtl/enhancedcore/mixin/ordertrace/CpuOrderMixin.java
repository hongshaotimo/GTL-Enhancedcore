package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.crafting.execution.CraftingCpuLogic;
import com.gtl.enhancedcore.common.ordertrace.DispatchBook;
import com.gtl.enhancedcore.common.ordertrace.TraceAlerts;
import org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.TransfiniteCraftingLogic;
import org.gtlcore.gtlcore.integration.ae2.graph.GraphCpuController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {CraftingCpuLogic.class, TransfiniteCraftingLogic.class}, remap = false)
abstract class CpuOrderMixin {
    @Shadow(remap = false) public abstract ICraftingLink getLastLink();

    @Inject(method = "trySubmitJob", at = @At("RETURN"), require = 1)
    private void trace$submit(IGrid grid, ICraftingPlan plan, IActionSource source, ICraftingRequester requester,
                             CallbackInfoReturnable<ICraftingSubmitResult> result) {
        if (result.getReturnValue().successful() && !GraphCpuController.isGraphPlan(plan)) {
            DispatchBook.submitted(getLastLink(), plan);
            TraceAlerts.confirm(grid, getLastLink(), plan, source, requester);
        }
    }
}
