package com.gtl.enhancedcore.common.processreview;

import appeng.api.stacks.*;
import com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs;
import com.gtl.enhancedcore.mixin.gtlcore.PatternCutBufferAccess;
import com.lowdragmc.lowdraglib.misc.ItemStackTransfer;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import com.lowdragmc.lowdraglib.side.fluid.IFluidTransfer;
import java.util.*;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** A real subslot, never a ghost, a program selector, a pattern slot or an order inventory. */
record CatalystPort(int slot, boolean fluid, int index) {
    static CatalystPort choose(MEPatternBufferPartMachine b,int slot,AEKey key,long amount,Set<CatalystPort> reserved) {
        boolean fluid=key instanceof AEFluidKey;
        var source=new CatalystPort(slot,fluid,0);
        int size=fluid ? source.tanks(b).getTanks() : source.items(b).getSlots();
        for (boolean occupied:new boolean[]{true,false}) for (int i=0;i<size;i++) {
            var port=new CatalystPort(slot,fluid,i);
            if (reserved.contains(port) || (port.count(b,key)>0)!=occupied) continue;
            if (port.insert(b,key,amount,true)==amount) { reserved.add(port);return port; }
        }
        return null;
    }
    private ItemStackTransfer items(MEPatternBufferPartMachine buffer) {
        return slot<0 ? buffer.getSharedCatalystInventory().storage : ((PatternCutBufferAccess)buffer).enhancedcore$cutItems()[slot];
    }
    private IFluidTransfer tanks(MEPatternBufferPartMachine buffer) {
        return slot<0 ? buffer.getSharedCatalystTank() : ((PatternCutBufferAccess)buffer).enhancedcore$cutFluids()[slot];
    }
    long count(MEPatternBufferPartMachine b,AEKey key) {
        if (fluid) {
            var value=tanks(b).getFluidInTank(index);
            return value.isEmpty()?0:key.equals(IvRecipeInputs.fluidKey(value))?value.getAmount():-1;
        }
        var stack=items(b).getStackInSlot(index);
        return stack.isEmpty()?0:key.equals(AEItemKey.of(stack))?stack.getCount():-1;
    }
    long insert(MEPatternBufferPartMachine buffer,AEKey key,long amount,boolean simulate) {
        if (amount<=0 || count(buffer,key)<0) return 0;
        if (fluid && key instanceof AEFluidKey f) {
            var transfer=tanks(buffer);
            var stack=FluidStack.create(f.getFluid(),amount,f.getTag());
            if (!transfer.supportsFill(index) || !transfer.isFluidValid(index,stack)) return 0;
            return transfer.fill(index,stack,simulate,!simulate);
        }
        if (!fluid && key instanceof AEItemKey item && amount<=Integer.MAX_VALUE) {
            var transfer=items(buffer);
            var value=item.toStack((int)amount);
            if (!transfer.isItemValid(index,value)) return 0;
            return amount-transfer.insertItem(index,value,simulate,!simulate).getCount();
        }
        return 0;
    }
}
