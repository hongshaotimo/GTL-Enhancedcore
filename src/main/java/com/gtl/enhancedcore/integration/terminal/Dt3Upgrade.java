package com.gtl.enhancedcore.integration.terminal;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.machine.dt3.Dt3Machine;
import com.gtl.enhancedcore.common.performance.Dt3TerminalGuard;
import com.gtl.enhancedcore.common.util.BlockReplacementTransaction;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.Protection;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.ModList;

import static com.gtl.enhancedcore.integration.terminal.Dt3Terminal.COUNT;
import static com.gtl.enhancedcore.integration.terminal.Dt3Terminal.tell;

/** Only for a completely formed, idle DT-3. Never stage debits across ticks or storage providers. */
final class Dt3Upgrade {
    private Dt3Upgrade() {}

    private static boolean permitted(ServerPlayer player, BlockPos pos, boolean edit) {
        var level = player.serverLevel();
        if (!level.hasChunkAt(pos) || level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || !level.mayInteract(player, pos)
                || edit && !player.mayUseItemAt(pos, Direction.UP, player.getMainHandItem())) return false;
        if (!ModList.get().isLoaded("ftbchunks")) return true;
        var chunks = FTBChunksAPI.api();
        return chunks.isManagerLoaded() && !chunks.getManager().shouldPreventInteraction(player, InteractionHand.MAIN_HAND,
                pos, edit ? Protection.EDIT_BLOCK : Protection.INTERACT_BLOCK, null);
    }

    static boolean schedule(ServerPlayer player, Dt3Machine forge, List<BlockPos> positions, Block old, Block target) {
        // ForgeHooks.onPlaceItem owns the snapshot list until Item.useOn returns.
        var level = player.serverLevel();
        var server = level.getServer();
        var origin = forge.getPos();
        var front = forge.getFrontFacing();
        var up = forge.getUpwardsFacing();
        boolean flipped = forge.isFlipped(), creative = player.isCreative();
        var terminal = player.getMainHandItem().copy();
        server.tell(new TickTask(server.getTickCount(), () -> {
            if (player.hasDisconnected() || !player.isAlive() || player.level() != level) return;
            if (!player.mayBuild() || player.isSpectator() || player.isCreative() != creative
                    || !player.canReach(origin, 1.5) || !ItemStack.matches(terminal, player.getMainHandItem())
                    || !player.getOffhandItem().is(target.asItem()) || !level.hasChunkAt(origin)
                    || MetaMachine.getMachine(level, origin) != forge || forge.getFrontFacing() != front
                    || forge.getUpwardsFacing() != up || forge.isFlipped() != flipped || !forge.isFormed()) {
                tell(player, "denied");
            } else if (forge.dt3().hasWork() || Dt3TerminalGuard.busy(player, forge)) {
                tell(player, "idle");
            } else {
                exchange(player, forge, positions, old, target);
            }
        }));
        return true;
    }

    private static boolean exchange(ServerPlayer player, Dt3Machine forge, List<BlockPos> positions, Block old, Block target) {
        var level = player.serverLevel();
        var cells = new HashSet<>(positions);
        if (cells.size() != COUNT || !permitted(player, forge.getPos(), false)) return tell(player, "denied");
        for (var pos : cells) {
            for (var face : Direction.Plane.HORIZONTAL)
                if (!level.hasChunkAt(pos.relative(face))) return tell(player, "loaded");
            if (!permitted(player, pos, true)) return tell(player, "denied");
        }
        boolean creative = player.isCreative();
        ItemStack terminal = player.getMainHandItem().copy();
        if (!creative && !swap(player.getInventory(), old, target, false)) return tell(player, "stock", target.getName());
        var after = target.defaultBlockState();
        var result = BlockReplacementTransaction.place(level, player, positions.getFirst(), after, () -> {
            for (var pos : positions)
                if (!level.getBlockState(pos).is(old) || !level.setBlock(pos, after, 3)) return false;
            return true;
        }, pos -> cells.contains(pos) && permitted(player, pos, true), () -> {
            // Recheck everything mutable after Forge listeners and before the single commit.
            if (!player.isAlive() || player.isSpectator() || !player.mayBuild() || player.isCreative() != creative
                    || player.level() != level || !ItemStack.matches(terminal, player.getMainHandItem())
                    || !player.getOffhandItem().is(target.asItem()) || !permitted(player, forge.getPos(), false)
                    || MetaMachine.getMachine(level, forge.getPos()) != forge || !forge.isFormed()
                    || forge.dt3().hasWork() || Dt3TerminalGuard.busy(player, forge)) return false;
            for (var pos : cells) if (!level.getBlockState(pos).is(target)) return false;
            return creative || swap(player.getInventory(), old, target, true);
        });
        return switch (result) {
            case PLACED, PLACED_WITH_WARNING -> {
                // The transaction verified all 704 cells and committed the inventory exchange.
                forge.centralCoilsReplaced(target);
                yield tell(player, "done", target.getName());
            }
            default -> tell(player, "denied");
        };
    }

    /** Simulate on detached stacks. Never auto-equip armor, spill items or overwrite an unrelated offhand. */
    private static boolean swap(Inventory inventory, Block old, Block target, boolean commit) {
        int main = inventory.items.size();
        var slots = new ItemStack[main + 1];
        int needed = COUNT;
        var wanted = new ItemStack(target);
        for (int i = 0; i <= main; i++) {
            var stack = slots[i] = inventory.getItem(i == main ? Inventory.SLOT_OFFHAND : i).copy();
            if (needed > 0 && ItemStack.isSameItemSameTags(stack, wanted)) {
                int take = Math.min(needed, stack.getCount());
                stack.shrink(take);
                needed -= take;
            }
        }
        if (needed != 0) return false;
        var refund = new ItemStack(old);
        int left = COUNT;
        for (int i = 0; i <= main && left > 0; i++) {
            var stack = slots[i];
            if (!stack.isEmpty() && !ItemStack.isSameItemSameTags(stack, refund)) continue;
            if (i == main && inventory.getItem(Inventory.SLOT_OFFHAND).isEmpty()) continue;
            int returned = Math.min(left, Math.min(refund.getMaxStackSize(), inventory.getMaxStackSize()) - stack.getCount());
            if (returned <= 0) continue;
            slots[i] = refund.copyWithCount(stack.getCount() + returned);
            left -= returned;
        }
        if (left != 0) return false;
        if (commit) {
            for (int i = 0; i <= main; i++) {
                int slot = i == main ? Inventory.SLOT_OFFHAND : i;
                if (!ItemStack.matches(inventory.getItem(slot), slots[i])) inventory.setItem(slot, slots[i]);
            }
            inventory.setChanged();
        }
        return true;
    }
}
