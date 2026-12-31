package com.gtl.enhancedcore.mixin.gtceu;

import com.gtl.enhancedcore.common.performance.structure.StructureHeight;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.gtlcore.gtlcore.api.pattern.PatternCapacityHints;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Preserve both of Core's initial capacities. Only the position cache needs bounds. */
@Mixin(value = PatternCapacityHints.class, remap = false)
public abstract class StructureHeightMixin {
    // Forge 47.4.16 resolves overloads of NEW by owner. Core fix2 emits the sized branch first.
    @Redirect(method = "newCache", at = @At(value = "NEW",
            target = "it/unimi/dsi/fastutil/longs/LongOpenHashSet", ordinal = 0), require = 1, allow = 1)
    private LongOpenHashSet enhancedcore$sizedPositions(int expected) {
        return new StructureHeight(expected);
    }

    @Redirect(method = "newCache", at = @At(value = "NEW",
            target = "it/unimi/dsi/fastutil/longs/LongOpenHashSet", ordinal = 1), require = 1, allow = 1)
    private LongOpenHashSet enhancedcore$initialPositions() {
        return new StructureHeight();
    }
}
