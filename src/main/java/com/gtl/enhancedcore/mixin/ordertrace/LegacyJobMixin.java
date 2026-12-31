package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.crafting.CraftingLink;
import appeng.crafting.execution.ExecutingCraftingJob;
import com.gtl.enhancedcore.common.ordertrace.TraceFigures;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bind only the live link instance, including on load. The extended job class is package-private. */
@Mixin(value = ExecutingCraftingJob.class,
        targets = "org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.TransfiniteCraftingJob", remap = false)
abstract class LegacyJobMixin implements TraceFigures.LegacyJob {
    @Shadow(remap = false) @Final private CraftingLink link;
    @Shadow(remap = false) private long remainingAmount;
    @Override public long trace$remaining() { return remainingAmount; }

    @Inject(method = "<init>", at = @At("TAIL"), require = 1)
    private void trace$bound(CallbackInfo ci) { TraceFigures.track(link, this); }
}
