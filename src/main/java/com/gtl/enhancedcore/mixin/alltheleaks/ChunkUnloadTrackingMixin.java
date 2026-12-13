package com.gtl.enhancedcore.mixin.alltheleaks;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Marker for the post-apply binding; Mixin 0.8.5 cannot inject into this interface. */
@Pseudo
@Mixin(targets = "dev.uncandango.alltheleaks.mixin.Trackable", remap = false)
public interface ChunkUnloadTrackingMixin {}
