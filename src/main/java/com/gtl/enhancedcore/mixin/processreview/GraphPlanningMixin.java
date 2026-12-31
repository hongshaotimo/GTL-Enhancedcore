package com.gtl.enhancedcore.mixin.processreview;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKey;
import appeng.me.service.CraftingService;
import com.gtl.enhancedcore.common.processreview.RoutePlans;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.List;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Filter after the graph planner has added fuzzy and secondary candidates, never in its execution adapter. */
@Mixin(targets = "org.gtlcore.gtlcore.integration.ae2.graph.GtlPatternCatalog$Attempt", remap = false)
public abstract class GraphPlanningMixin {
    @Shadow @Final private CraftingService service;

    @ModifyReturnValue(method = "sources(Lappeng/api/stacks/AEKey;Lorg/gtlcore/gtlcore/integration/ae2/graph/ByproductPatternIndex;)Ljava/util/List;",
            at = @At("RETURN"), require = 1)
    private List<IPatternDetails> enhancedcore$plan(List<IPatternDetails> original, AEKey key) {
        var selected = RoutePlans.select(service, key, original);
        return selected == original ? original : List.copyOf(selected);
    }
}
