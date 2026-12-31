package com.gtl.enhancedcore.mixin.ordertrace.client;

import appeng.client.Point;
import appeng.client.gui.widgets.CPUSelectionList;
import appeng.menu.me.crafting.CraftingStatusMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = CPUSelectionList.class, remap = false)
public interface SelectionAccess {
    @Invoker("hitTestCpu") CraftingStatusMenu.CraftingCpuListEntry trace$hit(Point point);
}
