package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.crafting.execution.CraftingCpuLogic;
import com.gtl.enhancedcore.common.builder.RestockOrders;
import org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.TransfiniteCraftingLogic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Standalone AE submissions return success(null). Capture precisely the accepting CPU's link. */
@Mixin(value={CraftingCpuLogic.class,TransfiniteCraftingLogic.class},remap=false)
public abstract class RestockReceiptMixin {
    @Shadow(remap=false) public abstract ICraftingLink getLastLink();

    @Inject(method="trySubmitJob",at=@At("RETURN"),require=1)
    private void desk$accepted(IGrid grid,ICraftingPlan plan,IActionSource source,ICraftingRequester requester,
                               CallbackInfoReturnable<ICraftingSubmitResult> result) {
        if (requester==null && result.getReturnValue().successful())
            RestockOrders.accepted(grid,plan,source,getLastLink());
    }
}
