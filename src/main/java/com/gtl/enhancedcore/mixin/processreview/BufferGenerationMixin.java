package com.gtl.enhancedcore.mixin.processreview;

import com.gtl.enhancedcore.common.processreview.*;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=MEPatternBufferPartMachine.class,remap=false)
public abstract class BufferGenerationMixin {
    @Inject(method={"onPatternChange","reCalculateCatalystItemMap","reCalculateCatalystFluidMap"},at=@At("RETURN"))
    private void enhancedcore$inventoryChanged(int slot,CallbackInfo ci) {
        BufferSorting.invalidate((MEPatternBufferPartMachine)(Object)this);
    }
    @Inject(method="onLoad",at=@At("RETURN"))
    private void enhancedcore$resumeSort(CallbackInfo ci) {
        if ((Object)this instanceof BufferSorting.Holder holder) holder.enhancedcore$sorting().loaded();
    }
}
