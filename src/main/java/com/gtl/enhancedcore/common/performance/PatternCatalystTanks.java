package com.gtl.enhancedcore.common.performance;

import com.lowdragmc.lowdraglib.misc.FluidStorage;
import com.lowdragmc.lowdraglib.misc.FluidTransferList;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import com.lowdragmc.lowdraglib.side.fluid.IFluidTransfer;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;

/** Each pattern owns nine tanks. Empty tanks need just two fields in the original LDLib format. */
public final class PatternCatalystTanks extends FluidTransferList {
    private static final StringTag EMPTY_NAME = StringTag.valueOf(
            FluidStack.empty().saveToTag(new CompoundTag()).getString("FluidName"));

    public PatternCatalystTanks(List<IFluidTransfer> tanks) { super(tanks); }

    @Override
    public CompoundTag serializeNBT() {
        for (var tank : transfers) {
            if (tank == null || tank.getClass() != FluidStorage.class) return super.serializeNBT();
        }
        var entries = new ListTag();
        for (var tank : transfers) {
            var storage = (FluidStorage) tank;
            if (storage.getFluid() != FluidStack.empty()) {
                entries.add(storage.serializeNBT());
            } else {
                // Only the immutable scalar is shared. Copies, snapshots and NBT editors can modify any slot.
                var empty = new SmallCompoundTag();
                empty.put("FluidName", EMPTY_NAME);
                empty.putLong("Amount", 0L);
                entries.add(empty);
            }
        }
        var root = new SmallCompoundTag();
        root.put("tanks", entries);
        root.putByte("type", entries.getElementType());
        return root;
    }
}
