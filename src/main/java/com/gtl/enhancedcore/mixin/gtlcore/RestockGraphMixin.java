package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import com.gtl.enhancedcore.common.builder.RestockOrders;
import org.gtlcore.gtlcore.integration.ae2.graph.GraphCpuController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** GTLCore's graph injector can return at the head of the vanilla CPU's trySubmitJob. */
@Mixin(value=GraphCpuController.class,remap=false)
public abstract class RestockGraphMixin {
    @Inject(method="submit",at=@At("RETURN"),require=1)
    private void desk$graph(IGrid grid,ICraftingPlan plan,IActionSource source,ICraftingRequester requester,
                            CallbackInfoReturnable<ICraftingSubmitResult> result) {
        if (requester==null && result.getReturnValue().successful())
            RestockOrders.accepted(grid,plan,source,((GraphCpuController)(Object)this).link());
    }
}
