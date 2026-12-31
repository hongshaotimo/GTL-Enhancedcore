package com.gtl.enhancedcore.mixin.processreview;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.common.processreview.RoutePlans;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Collection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Only the recipe lookup for a new calculation. CPU dispatch and job recovery retain the native providers. */
@Mixin(value = org.gtlcore.gtlcore.integration.ae2.crafting.compiled.MaxFastExecutor.class, remap = false)
public abstract class FastPlanningMixin {
    @WrapOperation(method = "analyzeProgram", require = 1,
            at = @At(value = "INVOKE", target = "Lappeng/api/networking/crafting/ICraftingService;getCraftingFor(Lappeng/api/stacks/AEKey;)Ljava/util/Collection;"))
    private static Collection<IPatternDetails> enhancedcore$plan(ICraftingService service, AEKey key,
            Operation<Collection<IPatternDetails>> call) {
        return RoutePlans.select(service, key, call.call(service, key));
    }
}
