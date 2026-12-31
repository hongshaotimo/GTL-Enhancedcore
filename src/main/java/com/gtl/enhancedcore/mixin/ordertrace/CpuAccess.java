package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.api.networking.IGrid;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.menu.me.crafting.CraftingCPUMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = CraftingCPUMenu.class, remap = false)
public interface CpuAccess {
    @Accessor("grid") IGrid trace$grid();
    @Accessor("cpu") CraftingCPUCluster trace$cpu();
}
