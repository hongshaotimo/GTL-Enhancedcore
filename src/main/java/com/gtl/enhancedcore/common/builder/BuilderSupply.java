package com.gtl.enhancedcore.common.builder;

import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.Protection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;


interface BuilderSupply {
    enum Kind { NONE, WIRELESS, ME, CONTAINER }
    Kind kind();
    int raw(AEItemKey material, int count, boolean simulate);

    /** Only vanilla-equivalent, same-colour bare lamps may substitute for the tagged default.
     * Distinct crafted configurations are not currencies for one another. Track the actual
     * source key so a canceled flight can return the exact lamp that was taken. */
    static AEItemKey bareEquivalent(AEItemKey material) {
        if (material.getTag() == null || !(material.getItem() instanceof net.minecraft.world.item.BlockItem item)
                || !(item.getBlock() instanceof com.gregtechceu.gtceu.common.block.LampBlock lamp)
                || !material.getTag().equals(lamp.getTagFromState(lamp.defaultBlockState()))) return null;
        return AEItemKey.of(material.getItem());
    }

    default int extract(AEItemKey material, int count, boolean simulate) {
        return extract(material, count, simulate, null);
    }

    default int extract(AEItemKey material, int count, boolean simulate,
                        java.util.function.ObjIntConsumer<AEItemKey> escrow) {
        int exact = raw(material, count, simulate);
        if (!simulate && escrow != null && exact > 0) escrow.accept(material, exact);
        if (exact >= count) return exact;
        var bare = bareEquivalent(material);
        if (bare == null) return exact;
        int more = raw(bare, count - exact, simulate);
        if (!simulate && escrow != null && more > 0) escrow.accept(bare, more);
        return exact + more;
    }


    static BuilderSupply select(BuilderBlockEntity builder, ServerPlayer player) {
        var id = builder.wireless();
        if (id != null && BuilderWireless.accessible(player, id)) {
            var remote = BuilderWireless.bridge(player, id);
            if (remote != null) return new Network(Kind.WIRELESS, remote, remote.getGrid(), "wireless/"+id, IActionSource.ofPlayer(player));
        }
        var node = builder.node();
        if (node.isOnline() && node.isActive())
            return new Network(Kind.ME, node.getNode(), node.getGrid(), "wired/"+builder.getBlockPos().asLong(), IActionSource.ofPlayer(player, builder));
        var level = player.serverLevel();
        var pos = builder.container();
        if (pos != null && allowed(level, player, pos, false)) {
            var inventory = inventory(level, pos, builder.containerSide());
            if (inventory != null) return new Container(inventory);
        }
        return new BuilderSupply() {
            @Override public Kind kind() { return Kind.NONE; }
            @Override public int raw(AEItemKey item, int count, boolean simulate) { return 0; }
        };
    }

    static IItemHandler inventory(ServerLevel level, BlockPos pos, Direction side) {
        var entity = level.getBlockEntity(pos);
        return entity == null ? null : entity.getCapability(ForgeCapabilities.ITEM_HANDLER, side).orElse(null);
    }

    static boolean allowed(ServerLevel level, ServerPlayer player, BlockPos pos, boolean place) {
        return level.isLoaded(pos) && level.getWorldBorder().isWithinBounds(pos) && level.mayInteract(player, pos)
                && (!ModList.get().isLoaded("ftbchunks") || !FTBChunksAPI.api().isManagerLoaded()
                || !FTBChunksAPI.api().getManager().shouldPreventInteraction(player, InteractionHand.MAIN_HAND, pos,
                place ? Protection.EDIT_BLOCK : Protection.INTERACT_BLOCK, null));
    }

    record Network(Kind kind, appeng.api.networking.IGridNode node, appeng.api.networking.IGrid grid, String identity, IActionSource actor) implements BuilderSupply {
        @Override public int raw(AEItemKey item, int count, boolean simulate) {
            return (int) grid.getStorageService().getInventory().extract(item, count, simulate ? Actionable.SIMULATE : Actionable.MODULATE, actor);
        }
    }

    record Container(IItemHandler inventory) implements BuilderSupply {
        @Override public Kind kind() { return Kind.CONTAINER; }
        @Override public int raw(AEItemKey item, int count, boolean simulate) {
            int total = 0;
            for (int slot = 0; slot < inventory.getSlots() && total < count; slot++) {
                var stack = inventory.getStackInSlot(slot);
                if (!item.matches(stack)) continue;
                int request = count - total;
                ItemStack taken = inventory.extractItem(slot, request, simulate);
                total += taken.getCount();
            }
            return total;
        }
    }
}
