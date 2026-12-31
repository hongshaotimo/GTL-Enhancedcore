package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import com.gtl.enhancedcore.common.ordertrace.DispatchBook;
import com.gtl.enhancedcore.common.ordertrace.TraceAlerts;
import org.gtlcore.gtlcore.integration.ae2.graph.AeGraphPlan;
import org.gtlcore.gtlcore.integration.ae2.graph.GraphCpuController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GraphCpuController.class, remap = false)
abstract class GraphOrderMixin {
    @Inject(method = "submit", at = @At("RETURN"), require = 1)
    private void trace$submit(IGrid grid, ICraftingPlan plan, IActionSource source, ICraftingRequester requester,
                             CallbackInfoReturnable<ICraftingSubmitResult> result) {
        if (result.getReturnValue().successful()) {
            var link = ((GraphCpuController)(Object)this).link();
            DispatchBook.submitted(link, plan);
            TraceAlerts.confirm(grid, link, plan, source, requester);
        }
    }

    @Inject(method = "installReplan", at = @At("RETURN"), require = 1)
    private void trace$change(AeGraphPlan plan, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ()) DispatchBook.submitted(((GraphCpuController)(Object)this).link(), plan);
    }
}
