package com.gtl.enhancedcore.common.machine;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class NanoForgeUpgradePayment {
    private static final String GUI="gui.gtl_enhancedcore.nano_forge_series.";
    private NanoForgeUpgradePayment() {}
    public record Draft(InventoryPlan inventory, Component failure) {}

    public static Draft plan(Player player,int target) {
        InventoryPlan inv=new InventoryPlan(player.getInventory());
        for (var cost:NanoForgeUpgradeCost.items(target)) {
            long left=cost.getAmount();
            for (var s:inv.after) {
                if (left==0) break;
                if (s.isEmpty() || !cost.getIngredient().test(s)) continue;
                // ADD performs a plain shrink, so do not let a configured machine, carrier or
                // container get to that path. It is not enough to skip it in our simulation:
                // vanilla ADD would debit the earlier matching slot, so reject the whole click.
                var payload=s.save(new CompoundTag());
                if (s.hasTag() || payload.contains("ForgeCaps",Tag.TAG_COMPOUND)
                        && !payload.getCompound("ForgeCaps").isEmpty()
                        || s.getItem().hasCraftingRemainingItem(s)) {
                    return new Draft(null,Component.translatable(GUI+"unsafe_item",s.getHoverName()));
                }
                int take=(int)Math.min(left,s.getCount());
                left-=take;s.shrink(take);
            }
            if (left!=0) return new Draft(null,Component.translatable(GUI+"missing_items"));
        }
        return new Draft(inv,null);
    }

    public static final class InventoryPlan {
        private final Inventory inventory;
        private final List<ItemStack> before,after;
        private InventoryPlan(Inventory inventory) {
            this.inventory=inventory;
            before=inventory.items.stream().map(ItemStack::copy).toList();
            after=inventory.items.stream().map(ItemStack::copy).toList();
        }
        private boolean matches(List<ItemStack> expected) {
            if (expected.size()!=inventory.items.size()) return false;
            for (int i=0;i<expected.size();i++) {
                var a=expected.get(i);var b=inventory.items.get(i);
                if (a.isEmpty() && b.isEmpty()) continue;
                if (a.isEmpty() || b.isEmpty() || !a.save(new CompoundTag()).equals(b.save(new CompoundTag()))) return false;
            }
            return true;
        }
        public boolean unchanged() { return matches(before); }
        public boolean debited() { return matches(after); }
        public void rollback() { apply(before); }
        private void apply(List<ItemStack> values) {
            for (int i=0;i<values.size();i++) inventory.items.set(i,values.get(i).copy());
            inventory.setChanged();
        }
    }

}
