package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.stacks.AEKey;
import appeng.helpers.IMenuCraftingPacket;
import appeng.menu.me.crafting.CraftConfirmMenu;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = CraftConfirmMenu.class, remap = false)
public interface ConfirmAccess {
    @Accessor("result") ICraftingPlan trace$plan();
    @Accessor("whatToCraft") AEKey trace$target();
    @Accessor("autoCraftingQueue") List<IMenuCraftingPacket.AutoCraftEntry> trace$queue();
    @Accessor("autoCraftingQueue") void trace$queue(List<IMenuCraftingPacket.AutoCraftEntry> queue);
    @Accessor("requestedSlots") List<Integer> trace$requested();
    @Accessor("requestedSlots") void trace$requested(List<Integer> slots);
}
