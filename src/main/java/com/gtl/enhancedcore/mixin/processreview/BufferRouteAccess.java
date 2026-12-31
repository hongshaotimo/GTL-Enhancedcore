package com.gtl.enhancedcore.mixin.processreview;

import appeng.api.crafting.IPatternDetails;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read the slot's real published pattern after circuit extraction and IV routing. */
@Mixin(value = MEPatternBufferPartMachine.class, remap = false)
public interface BufferRouteAccess {
    @Accessor("slot2PatternMap") Int2ObjectMap<IPatternDetails> enhancedcore$patternsBySlot();
}
