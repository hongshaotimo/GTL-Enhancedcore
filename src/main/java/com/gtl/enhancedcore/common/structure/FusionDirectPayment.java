
package com.gtl.enhancedcore.common.structure;

import com.gtladd.gtladditions.api.machine.feature.TierCost;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Synchronous transaction over the player's main inventory. */
public final class FusionDirectPayment {
    private FusionDirectPayment() {}
    public record Checked(Plan plan, Component problem) {}

    public static Checked plan(ServerPlayer player, StructureTierTrait trait, List<TierCost> costs, int next) {
        var inv = player.getInventory();
        var originals = inv.items.stream().map(ItemStack::copy).toList();
        var finalItems = new ArrayList<>(originals.stream().map(ItemStack::copy).toList());

        for (int i = 0; i < costs.size(); i++) {
            var cost = costs.get(i);
            long count = cost.getAmount();
            long nativePaid = trait.paid(next, i);
            if (count <= 0 || nativePaid != 0)
                return reject("incompatible_payment", next);
            for (int slot = 0; slot < finalItems.size() && count > 0; slot++) {
                var stack = finalItems.get(slot);
                if (stack.isEmpty() || !cost.getIngredient().test(stack)) continue;
                int draw = (int)Math.min(count, stack.getCount());
                stack.shrink(draw);
                count -= draw;
            }
            if (count > 0) {
                var candidates = cost.getIngredient().getItems();
                var label = candidates.length > 0 ? candidates[0].getHoverName() : Component.literal("?");
                if (cost.getTag() != null) label = Component.literal("#" + cost.getTag().location());
                return reject("items_short", label, count);
            }
        }
        return new Checked(new Plan(player, originals, finalItems), null);
    }

    private static boolean same(ItemStack a, ItemStack b) {
        if (a.isEmpty() && b.isEmpty()) return true;
        return a.getCount() == b.getCount() && ItemStack.isSameItemSameTags(a, b);
    }
    private static Checked reject(String problem, Object... args) {
        return new Checked(null, Component.translatable("gui.gtl_enhancedcore.fusion_direct." + problem, args));
    }

    public static final class Plan {
        private final ServerPlayer player;
        private final List<ItemStack> beforeItems, afterItems;
        private boolean wroteItems;

        private Plan(ServerPlayer player, List<ItemStack> beforeItems, List<ItemStack> afterItems) {
            this.player = player;
            this.beforeItems = beforeItems; this.afterItems = afterItems;
        }

        public void debit() {
            var inv = player.getInventory().items;
            if (inv.size() != beforeItems.size()) throw new IllegalStateException("Inventory size changed");
            for (int i = 0; i < inv.size(); i++)
                if (!same(inv.get(i), beforeItems.get(i))) throw new IllegalStateException("Inventory changed before commit");
            wroteItems = true;
            for (int i = 0; i < inv.size(); i++)
                if (!same(beforeItems.get(i), afterItems.get(i))) inv.set(i, afterItems.get(i).copy());
            for (int i = 0; i < inv.size(); i++)
                if (!same(inv.get(i), afterItems.get(i))) throw new IllegalStateException("Non-exact inventory debit");
        }

        public void rollback() {
            var inv = player.getInventory().items;
            if (wroteItems) for (int i = 0; i < inv.size(); i++)
                if (!same(inv.get(i), beforeItems.get(i))) inv.set(i, beforeItems.get(i).copy());
        }

        public void sync() {
            if (wroteItems) player.getInventory().setChanged();
        }
    }
}
