package com.gtl.enhancedcore.mixin.parallelcheck;

import org.gtlcore.gtlcore.api.recipe.IParallelLogic;
import org.spongepowered.asm.mixin.Mixin;

/** Marks the actual GTL allocation interface for the pack's Mixin config plugin. */
@Mixin(value = IParallelLogic.class, remap = false, priority = 700)
public interface OrdinaryStockMixin {}
