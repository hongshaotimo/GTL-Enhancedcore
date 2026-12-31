package com.gtl.enhancedcore.mixin.processreview;

import appeng.me.service.CraftingService;
import com.gtl.enhancedcore.common.processreview.GridGeneration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Instance-local counters only. A split can retain the original grid object on one side. */
@Mixin(value = CraftingService.class, remap = false)
public abstract class GridGenerationMixin implements GridGeneration {
    @Unique private long enhancedcore$topology, enhancedcore$patterns;

    @Override public long enhancedcore$topology() { return enhancedcore$topology; }
    @Override public long enhancedcore$patterns() { return enhancedcore$patterns; }
    @Override public void enhancedcore$patternsChanged() { enhancedcore$patterns++; }

    @Inject(method = {"addNode","removeNode"}, at = @At("HEAD"), require = 2, allow = 2)
    private void enhancedcore$membership(CallbackInfo ci) { enhancedcore$topology++; }

    @Inject(method = "refreshNodeCraftingProvider", at = @At("HEAD"), require = 1, allow = 1)
    private void enhancedcore$provider(CallbackInfo ci) { enhancedcore$patternsChanged(); }
}
