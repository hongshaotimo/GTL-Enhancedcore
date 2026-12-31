package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gtl.enhancedcore.common.structure.FormedFacing;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.spongepowered.asm.mixin.Mixin;

/** Use LDLib's optional extra tag on initial and incremental sync without changing managed field indices. */
@Mixin(value = MetaMachineBlockEntity.class, remap = false)
public abstract class MatchedFacingSyncMixin implements IMachineBlockEntity {
    @Override
    public void writeCustomSyncData(CompoundTag tag) {
        if (getMetaMachine() instanceof FormedFacing facing) {
            Direction front = facing.enhancedcore$matchedFront();
            if (front != null) tag.putByte(FormedFacing.KEY, (byte) front.get2DDataValue());
        }
    }

    @Override
    public void readCustomSyncData(CompoundTag tag) {
        if (getMetaMachine() instanceof FormedFacing facing && tag.contains(FormedFacing.KEY, Tag.TAG_BYTE)) {
            int front = tag.getByte(FormedFacing.KEY);
            if (front >= 0 && front < 4) facing.enhancedcore$setMatchedFront(Direction.from2DDataValue(front));
        }
    }
}
