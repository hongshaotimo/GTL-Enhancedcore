package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.api.crafting.IPatternDetails;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.TransfiniteCraftingJob", remap = false)
public interface ExtendedTasks {
    @Accessor("tasks") Object2LongMap<IPatternDetails> trace$tasks();
}
