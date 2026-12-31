package com.gtl.enhancedcore.mixin.ae2;

import appeng.api.stacks.AEKeyType;
import appeng.me.cells.BasicCellInventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = BasicCellInventory.class, remap = false)
public interface BasicCellKeyTypeAccessor {
    @Accessor("keyType")
    AEKeyType enhancedcore$keyType();
}
