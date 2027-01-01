// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.common.machine.ore.OreCenterMachine;
import com.gtladd.gtladditions.api.machine.feature.TierCost;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class FusionDirectPayment {
    private FusionDirectPayment() {
    }

    public static FusionDirectPayment.Checked plan(ServerPlayer player, StructureTierTrait trait, List<TierCost> costs, int next) {
        Inventory inv = player.getInventory();
        List<ItemStack> originals = inv.items.stream().<ItemStack>map(ItemStack::copy).toList();
        ArrayList<ItemStack> finalItems = new ArrayList<>(originals.stream().map(ItemStack::copy).toList());
        boolean credits = trait.getMachine() instanceof OreCenterMachine;
        boolean protect = trait.getMachine() instanceof NanoForgeSeriesMachine;
        long[] ledger = trait.getPayment();
        if (ledger.length != 0 && ledger.length != costs.size()) {
            return reject("incompatible_payment", next);
        } else {
            for (int i = 0; i < costs.size(); i++) {
                TierCost cost = costs.get(i);
                long count = cost.getAmount();
                long nativePaid = trait.paid(next, i);
                if (count <= 0L || nativePaid < 0L || nativePaid > count || !credits && nativePaid != 0L) {
                    return reject("incompatible_payment", next);
                }

                long var20 = count - nativePaid;
                Component protectedItem = null;

                for (int slot = 0; slot < finalItems.size() && var20 > 0L; slot++) {
                    ItemStack stack = finalItems.get(slot);
                    if (!stack.isEmpty() && cost.getIngredient().test(stack)) {
                        if (protect) {
                            CompoundTag nbt = stack.save(new CompoundTag());
                            if (stack.hasTag() || !nbt.getCompound("ForgeCaps").isEmpty() || stack.getItem().hasCraftingRemainingItem(stack)) {
                                protectedItem = stack.getHoverName();
                                continue;
                            }
                        }

                        int draw = (int)Math.min(var20, (long)stack.getCount());
                        stack.shrink(draw);
                        var20 -= draw;
                    }
                }

                if (var20 > 0L) {
                    if (protectedItem != null) {
                        return new FusionDirectPayment.Checked(
                            null, Component.translatable("gui.gtl_enhancedcore.nano_forge_series.unsafe_item", new Object[]{protectedItem})
                        );
                    }

                    ItemStack[] candidates = cost.getIngredient().getItems();
                    Component label = (Component)(candidates.length > 0 ? candidates[0].getHoverName() : Component.literal("?"));
                    if (cost.getTag() != null) {
                        label = Component.literal("#" + cost.getTag().location());
                    }

                    return reject("items_short", label, var20);
                }
            }

            return new FusionDirectPayment.Checked(new FusionDirectPayment.Plan(player, originals, finalItems), null);
        }
    }

    private static boolean same(ItemStack a, ItemStack b) {
        return a.isEmpty() && b.isEmpty() ? true : a.getCount() == b.getCount() && ItemStack.isSameItemSameTags(a, b);
    }

    private static FusionDirectPayment.Checked reject(String problem, Object... args) {
        return new FusionDirectPayment.Checked(null, Component.translatable("gui.gtl_enhancedcore.fusion_direct." + problem, args));
    }

    public record Checked(FusionDirectPayment.Plan plan, Component problem) {
    }

    public static final class Plan {
        private final ServerPlayer player;
        private final List<ItemStack> beforeItems;
        private final List<ItemStack> afterItems;
        private boolean wroteItems;

        private Plan(ServerPlayer player, List<ItemStack> beforeItems, List<ItemStack> afterItems) {
            this.player = player;
            this.beforeItems = beforeItems;
            this.afterItems = afterItems;
        }

        public void debit() {
            NonNullList<ItemStack> inv = this.player.getInventory().items;
            if (inv.size() != this.beforeItems.size()) {
                throw new IllegalStateException("Inventory size changed");
            } else {
                for (int i = 0; i < inv.size(); i++) {
                    if (!FusionDirectPayment.same(inv.get(i), this.beforeItems.get(i))) {
                        throw new IllegalStateException("Inventory changed before commit");
                    }
                }

                this.wroteItems = true;

                for (int ix = 0; ix < inv.size(); ix++) {
                    if (!FusionDirectPayment.same(this.beforeItems.get(ix), this.afterItems.get(ix))) {
                        inv.set(ix, this.afterItems.get(ix).copy());
                    }
                }

                for (int ixx = 0; ixx < inv.size(); ixx++) {
                    if (!FusionDirectPayment.same(inv.get(ixx), this.afterItems.get(ixx))) {
                        throw new IllegalStateException("Non-exact inventory debit");
                    }
                }
            }
        }

        public void rollback() {
            NonNullList<ItemStack> inv = this.player.getInventory().items;
            if (this.wroteItems) {
                for (int i = 0; i < inv.size(); i++) {
                    if (!FusionDirectPayment.same(inv.get(i), this.beforeItems.get(i))) {
                        inv.set(i, this.beforeItems.get(i).copy());
                    }
                }
            }
        }

        public void sync() {
            if (this.wroteItems) {
                this.player.getInventory().setChanged();
            }
        }
    }
}
