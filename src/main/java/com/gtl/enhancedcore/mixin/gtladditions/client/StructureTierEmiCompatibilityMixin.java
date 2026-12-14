package com.gtl.enhancedcore.mixin.gtladditions.client;

import org.spongepowered.asm.mixin.Mixin;

/** Applies the optional EMI compatibility patch in PerformanceMixinPlugin. */
@Mixin(targets = "com.gtladd.gtladditions.api.machine.gui.StructureTierPage$TierScreenWidget", remap = false)
public abstract class StructureTierEmiCompatibilityMixin {}
