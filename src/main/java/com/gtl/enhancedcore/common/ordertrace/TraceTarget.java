package com.gtl.enhancedcore.common.ordertrace;

import static com.gtl.enhancedcore.common.ordertrace.TraceView.*;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.parts.IPartHost;
import appeng.api.stacks.AEItemKey;
import appeng.api.util.DimensionalBlockPos;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import appeng.me.service.CraftingService;
import appeng.parts.AEBasePart;
import appeng.util.Platform;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.feature.IGridConnectedMachine;
import com.gtl.enhancedcore.common.grid.*;
import com.gtl.enhancedcore.common.performance.PatternBufferAccess;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.mixin.ordertrace.BufferAccess;
import com.gtl.enhancedcore.mixin.ordertrace.ProviderAccess;
import com.gtl.enhancedcore.mixin.processreview.BufferRouteAccess;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Server-only capability, scoped to the exact live source and (when available) the accepting IV task. */
record TraceTarget(ICraftingProvider provider, PatternContainer source, BlockEntity entity,
                   WorkableMultiblockMachine control, IvJob job, IPatternDetails pattern,
                   int slot, AEItemKey identity, boolean planned) {
    static boolean allowed(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return level == player.serverLevel() && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null
                && FTBChunksAPI.api().isManagerLoaded() && GridAccess.visible(player, level, pos)
                && Platform.hasPermissions(new DimensionalBlockPos(level, pos), player);
    }

    static BlockEntity entity(Object source) {
        if (source instanceof MetaMachine m) return m.getHolder().getSelf();
        if (source instanceof AEBasePart part) return part.getBlockEntity();
        if (source instanceof BlockEntity be) return be;
        return null;
    }

    static boolean present(ServerPlayer player, BlockEntity be) {
        if (be == null || be.isRemoved() || !(be.getLevel() instanceof ServerLevel level)) return false;
        var pos = be.getBlockPos();
        if (!allowed(player, level, pos)) return false;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk != null && chunk.getBlockEntity(pos) == be;
    }

    static String availability(ServerPlayer player, BlockEntity be) {
        if (be == null) return "relink";
        if (!(be.getLevel() instanceof ServerLevel level) || player.serverLevel() != level) return "dimension";
        var at = be.getBlockPos();
        var chunk = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
        if (chunk == null) return "unloaded";
        if (!allowed(player, level, at)) return "denied";
        if (be.isRemoved() || chunk.getBlockEntity(at) != be) return "replaced";
        return null;
    }

    /** No world, inventory, name or location is included when a relationship cannot be verified. */
    static String missing(ServerPlayer player, IGrid grid, ICraftingProvider provider, IvJob job) {
        Object host = provider instanceof ProviderAccess access ? access.trace$host() : provider;
        String reason = availability(player, entity(host));
        if (reason != null) return reason;
        if (!(host instanceof PatternContainer container) || !container.isVisibleInTerminal()) return "denied";
        if (container.getGrid() != grid) return "network";
        if (job == null || job.trace == null) return "relink";
        var at = job.trace.position;
        var level = player.serverLevel();
        if (level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) == null) return "unloaded";
        if (!allowed(player, level, at)) return "denied";
        var control = GridAccess.at(level, at);
        if (control == null) return "removed";
        if (!(control instanceof WorkableMultiblockMachine machine) || !job.trace.matches(machine)) return "replaced";
        return "binding";
    }

    static TraceTarget resolve(ServerPlayer player, IGrid grid, ICraftingProvider provider,
                               IPatternDetails pattern, IvJob job, boolean planned) {
        Object owner = provider instanceof ProviderAccess access ? access.trace$host() : provider;
        if (!(owner instanceof PatternContainer container)) return null;
        var be = entity(owner);
        if (!present(player, be) || !container.isVisibleInTerminal() || container.getGrid() != grid) return null;
        if (owner instanceof MetaMachine m && GridAccess.at(player.serverLevel(), m.getPos()) != m) return null;
        if (owner instanceof AEBasePart part && (!(be instanceof IPartHost host) || host.getPart(part.getSide()) != part)) return null;
        if (provider instanceof ProviderAccess access && (access.trace$host().getLogic() != provider
                || access.trace$node().getGrid() != grid)) return null;

        WorkableMultiblockMachine control = null;
        int slot = -1;
        AEItemKey expected = null;
        if (job != null) {
            if (!(provider instanceof MEPatternBufferPartMachine b) || job.trace == null) return null;
            var state = IvBuffers.state(b);
            if (state == null || !state.healthy() || !job.trace.buffer.equals(state.identity) || !state.jobs.contains(job)) return null;
            if (GridAccess.at(player.serverLevel(), job.trace.position) instanceof WorkableMultiblockMachine machine
                    && job.trace.matches(machine) && state.owner.equals(IvBuffers.ownerKey(machine))
                    && present(player, entity(machine)) && (!machine.isFormed() || IvBuffers.controller(b) == machine))
                control = machine;
            expected = job.trace.pattern(job);
            if (expected == null) return null;
            slot = job.slot;
        } else if (pattern != null) {
            expected = pattern.getDefinition();
            if (provider instanceof MEPatternBufferPartMachine buffer) {
                var tag = expected.getTag();
                if (tag != null && tag.contains(IvBuffers.ROUTE_KEY)) {
                    var route = tag.getCompound(IvBuffers.ROUTE_KEY);
                    var state = IvBuffers.state(buffer);
                    if (state == null || !route.hasUUID("buffer") || !route.getUUID("buffer").equals(state.identity)) return null;
                    slot = route.getInt("slot");
                    expected = AEItemKey.of(ItemStack.of(route.getCompound("original")));
                } else {
                    Integer index = ((BufferAccess)buffer).trace$slot(pattern);
                    if (index != null && index >= 0 && index < PatternBufferAccess.usableSlots(buffer)
                            && pattern.equals(((BufferRouteAccess)buffer).enhancedcore$patternsBySlot().get(index))) {
                        slot = index;
                        expected = AEItemKey.of(buffer.getPatternInventory().getStackInSlot(slot));
                    }
                }
            }
        }
        if (expected != null) slot = locate(container, expected, slot);
        return new TraceTarget(provider, container, be, control, job, pattern, slot, expected, planned);
    }

    private static int locate(PatternContainer container, AEItemKey expected, int preferred) {
        var slots = container.getTerminalPatternInventory();
        if (preferred >= 0 && preferred < slots.size() && expected.matches(slots.getStackInSlot(preferred))) return preferred;
        // The assembly already maintains a sparse index. An old dispatch can survive a sort or a cut.
        // Never jump to the first duplicate, a different machine, or an unverified stale index.
        if (container instanceof BufferRouteAccess access) {
            int found = -1;
            for (int i : access.enhancedcore$patternsBySlot().keySet()) {
                if (i < 0 || i >= slots.size() || !expected.matches(slots.getStackInSlot(i))) continue;
                if (found >= 0) return -1;
                found = i;
            }
            return found;
        }
        // Unindexed inventories are searched only in this source. Duplicate matches are not a location.
        if (slots.size() > 512) return -1;
        int found = -1;
        for (int i = 0; i < slots.size(); i++) {
            if (!expected.matches(slots.getStackInSlot(i))) continue;
            if (found >= 0) return -1;
            found = i;
        }
        return found;
    }

    boolean online() {
        if (provider instanceof ProviderAccess p) return p.trace$node().isActive();
        return provider instanceof IGridConnectedMachine m && m.getMainNode().isActive();
    }

    boolean valid(ServerPlayer player, IGrid grid, int action) {
        if (planned) {
            boolean found = false;
            var service = (CraftingService)grid.getCraftingService();
            for (var candidate : service.getProviders(pattern)) if (candidate == provider) { found = true; break; }
            if (!found) return false;
        }
        var current = resolve(player, grid, provider, pattern, job, planned);
        if (current == null || current.entity != entity || current.source != source || current.control != control) return false;
        if (action == PATTERN && (current.slot != slot || !java.util.Objects.equals(current.identity, identity))) return false;
        return (current.actions(player) & action) != 0;
    }

    static boolean canOpen(ServerPlayer player, MetaMachine m) {
        if (!(m instanceof IUIMachine ui) || !present(player, entity(m))) return false;
        var face = m.hasFrontFacing() ? m.getFrontFacing() : Direction.UP;
        return ui.shouldOpenUI(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(m.getPos().getCenter(), face, m.getPos(), false));
    }

    int actions(ServerPlayer player) {
        int value = 0;
        if (control != null && canOpen(player, control)) value |= CONTROL;
        if (online() && (slot >= 0 || identity == null || source instanceof PatternProviderLogicHost && job == null
                && source.getTerminalPatternInventory().size() > 512)) {
            if (source instanceof MetaMachine m && canOpen(player, m)) value |= PATTERN;
            else if (source instanceof PatternProviderLogicHost) value |= PATTERN | PROVIDER;
        }
        if (control != null) value |= TRAVEL;
        else if (source instanceof MetaMachine && slot >= 0) value |= TRAVEL | TO_SOURCE;
        return value;
    }

    Component name() {
        if (control != null) {
            String name = GridInsights.customName(control);
            return name.isBlank() ? Component.translatable(control.getDefinition().getDescriptionId()) : Component.literal(name);
        }
        return sourceName();
    }
    Component sourceName() {
        if (source instanceof MEPatternBufferPartMachine buffer) {
            String name = buffer.getCustomName();
            if (name != null && !name.isBlank()) return Component.literal(name.substring(0, Math.min(name.length(), 80)));
        }
        if (source instanceof MetaMachine m) return Component.translatable(m.getDefinition().getDescriptionId());
        return entity.getBlockState().getBlock().getName();
    }
    BlockEntity target(int action) { return action == PATTERN || control == null ? entity : entity(control); }
    Direction facing() {
        if (control != null) return control.getFrontFacing();
        return source instanceof MetaMachine m && m.hasFrontFacing() ? m.getFrontFacing() : Direction.NORTH;
    }
}
