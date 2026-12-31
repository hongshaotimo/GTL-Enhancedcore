package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.api.networking.crafting.ICraftingPlan;
import appeng.crafting.CraftingCalculation;
import com.gtl.enhancedcore.common.ordertrace.LegacyTrace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CraftingCalculation.class, remap = false)
abstract class LegacyResultMixin {
    @Inject(method = "run()Lappeng/api/networking/crafting/ICraftingPlan;", at = @At("RETURN"), require = 1)
    private void trace$finish(CallbackInfoReturnable<ICraftingPlan> result) {
        LegacyTrace.finish((CraftingCalculation)(Object)this, result.getReturnValue());
    }
}
