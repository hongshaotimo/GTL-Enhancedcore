package com.gtl.enhancedcore.mixin.gtlcore.client;

import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import org.gtlcore.gtlcore.api.pattern.PatternMatchLayout;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Use Core's actual merged matcher, including predicates, parts, layer counts and IO. */
@Pseudo
@Mixin(targets = "com.gregtechceu.gtceu.api.pattern.BlockPattern", remap = false, priority = 900)
public interface PreviewSliceInvoker {
    @Dynamic("Merged by GTLCore's BlockPatternMixin")
    @Invoker(value = "gtlcore$matchSlice", remap = false)
    boolean enhanced$matchSlice(MultiblockState state, PatternMatchLayout.Traversal traversal,
                                 boolean predicates, int slice, int relativeZ);

    @Dynamic("Merged by GTLCore's BlockPatternMixin")
    @Invoker(value = "gtlcore$hasRequiredGlobalCounts", remap = false)
    boolean enhanced$globalCounts(MultiblockState state);
}
