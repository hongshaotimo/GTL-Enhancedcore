package com.gtl.enhancedcore.mixin.ae2;

import appeng.me.storage.MEInventoryHandler;
import appeng.util.prioritylist.IPartitionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = MEInventoryHandler.class, remap = false)
public interface DrivePolicyAccessor {
    @Accessor("partitionList")
    IPartitionList enhancedcore$driveFilter();

    @Accessor("voidOverflow")
    boolean enhancedcore$voidOverflow();
}
