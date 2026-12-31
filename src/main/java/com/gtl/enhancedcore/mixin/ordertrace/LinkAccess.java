package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.api.networking.crafting.ICraftingCPU;
import appeng.crafting.CraftingLink;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = CraftingLink.class, remap = false)
public interface LinkAccess {
    @Accessor("cpu") ICraftingCPU trace$cpu();
}
