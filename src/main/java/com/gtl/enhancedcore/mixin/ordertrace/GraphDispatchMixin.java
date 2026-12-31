package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.CraftingLink;
import com.gtl.enhancedcore.common.ordertrace.DispatchBook;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.cgse.core.GraphRecipe;
import org.gtlcore.gtlcore.integration.ae2.graph.GraphDispatchContext;
import org.gtlcore.gtlcore.integration.ae2.graph.GtlExecutionAdapter;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GtlExecutionAdapter.class, remap = false)
abstract class GraphDispatchMixin {
    @Shadow @Final private CraftingLink link;
    @Shadow private IPatternDetails selectedPattern;
    @Shadow private String reason;

    // The adapter's reasonMask falls back to the last probed recipe for unrelated keys.
    // Keep this preflight separate from a push, including on the busy and low power paths.
    @Inject(method = "capacity", at = @At("RETURN"), require = 1)
    private void trace$capacity(GraphRecipe<AEKey> recipe, long requested, CallbackInfoReturnable<Long> cir) {
        DispatchBook.capacity(link, recipe, selectedPattern, cir.getReturnValueJ() > 0 ? "" : reason);
    }

    // Only the final call, inside GraphDispatchContext.call. Probing provider capacity is not an attempt.
    @WrapOperation(method = "lambda$push$3", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/crafting/ICraftingProvider;pushPattern(Lappeng/api/crafting/IPatternDetails;[Lappeng/api/stacks/KeyCounter;)Z"), require = 1)
    private boolean trace$push(ICraftingProvider provider, IPatternDetails pattern, KeyCounter[] inputs, Operation<Boolean> push) {
        var graph = GraphDispatchContext.controller();
        return DispatchBook.push(graph == null ? null : graph.link(), provider, pattern, inputs,
                GraphDispatchContext.operations(), GraphDispatchContext.selectedInputs(),
                () -> push.call(provider, pattern, inputs));
    }
}
