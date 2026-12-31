package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.api.networking.crafting.ICraftingCPU;
import appeng.menu.me.crafting.CraftingStatusMenu;
import java.util.WeakHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = CraftingStatusMenu.class, remap = false)
public interface StatusAccess {
    @Accessor("cpuSerialMap") WeakHashMap<ICraftingCPU, Integer> trace$serials();
}
