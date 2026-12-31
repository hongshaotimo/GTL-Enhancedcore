package com.gtl.enhancedcore.mixin.faulthistory;

import appeng.crafting.CraftingLink;
import com.gtl.enhancedcore.common.faulthistory.FaultRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A standalone player job has no nexus, so markDone may never call setDone. */
@Mixin(value = CraftingLink.class, remap = false)
public abstract class OrderEndMixin {
    @Inject(method = "markDone", at = @At("RETURN"), require = 1)
    private void fault$completed(CallbackInfo ci) {
        FaultRuntime.terminal((CraftingLink)(Object)this);
    }

    @Inject(method = {"setDone", "setCanceled"}, at = @At("RETURN"), require = 2)
    private void fault$ended(boolean value, CallbackInfo ci) {
        if (value) FaultRuntime.terminal((CraftingLink)(Object)this);
    }
}
