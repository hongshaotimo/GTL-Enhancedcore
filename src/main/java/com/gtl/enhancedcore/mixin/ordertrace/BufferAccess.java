package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.api.crafting.IPatternDetails;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = MEPatternBufferPartMachineBase.class, remap = false)
public interface BufferAccess {
    @Invoker("getSlotIndexForPattern") Integer trace$slot(IPatternDetails pattern);
}
