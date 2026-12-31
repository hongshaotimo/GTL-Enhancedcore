package com.gtl.enhancedcore.mixin.processreview;

import com.gtl.enhancedcore.common.processreview.BufferSorting;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=MESuperPatternBufferPartMachine.class,remap=false)
public abstract class SuperSortMixin implements BufferSorting.Holder {
    @Unique private BufferSorting enhancedcore$sortState;
    @Override public BufferSorting enhancedcore$sorting() {
        if (enhancedcore$sortState==null)
            enhancedcore$sortState=new BufferSorting((MESuperPatternBufferPartMachine)(Object)this);
        return enhancedcore$sortState;
    }
    // ADD implements its own wide-slot callback without a call to the GTL parent.
    @Inject(method="onPatternChange",at=@At("RETURN"))
    private void enhancedcore$queueSort(int slot,CallbackInfo ci) {
        enhancedcore$sorting().changed(slot);
    }
    @Inject(method="saveCustomPersistedData",at=@At("RETURN"))
    private void enhancedcore$saveSort(CompoundTag tag,boolean drop,CallbackInfo ci) {
        if (enhancedcore$sortState!=null) enhancedcore$sortState.save(tag,drop);
    }
    @Inject(method="loadCustomPersistedData",at=@At("RETURN"))
    private void enhancedcore$loadSort(CompoundTag tag,CallbackInfo ci) {
        enhancedcore$sorting().load(tag);
    }
}
