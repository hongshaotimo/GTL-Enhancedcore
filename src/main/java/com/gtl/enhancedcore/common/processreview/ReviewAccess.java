package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.ReviewData.tr;

import appeng.api.inventories.InternalInventory;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.parts.IPartHost;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import appeng.parts.AEBasePart;
import appeng.util.Platform;
import appeng.api.util.DimensionalBlockPos;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockPartControllerPositionsAccessor;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.Protection;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEIOPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

final class ReviewAccess {
    private ReviewAccess() {}
    private static final String KEY = "ProcessTerminalGrid";
    record Anchor(String dimension, BlockPos pos, Direction face) {}

    static Anchor anchor(ItemStack item) {
        CompoundTag tag = item.getTagElement(KEY);
        if (tag == null || !tag.contains("pos", Tag.TAG_LONG) || !tag.contains("dimension", Tag.TAG_STRING)) return null;
        return new Anchor(tag.getString("dimension"), BlockPos.of(tag.getLong("pos")),
                Direction.from3DDataValue(tag.getByte("face")));
    }

    static boolean mayRead(ServerPlayer player, InteractionHand hand, ServerLevel level, BlockPos pos) {
        if (!player.isAlive() || player.isSpectator() || !level.getWorldBorder().isWithinBounds(pos)
                || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                || !level.mayInteract(player, pos)) return false;
        var claims = FTBChunksAPI.api().getManager();
        if (level == player.serverLevel()) {
            return Platform.hasPermissions(new DimensionalBlockPos(level, pos), player)
                    && !claims.shouldPreventInteraction(player, hand, pos, Protection.INTERACT_BLOCK, null);
        }
        // The FTB interaction hook uses the player's current world. Check remote claims in their own dimension.
        var remote = claims.getChunk(new ChunkDimPos(level, pos));
        return remote == null || claims.getBypassProtection(player.getUUID())
                || remote.getTeamData().getTeam().getMembers().contains(player.getUUID());
    }

    static MetaMachine machine(ServerLevel level, BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : MetaMachine.getMachine(chunk, pos);
    }

    static IGridNode node(ServerLevel level, BlockPos pos, Direction face) {
        if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) return null;
        if (machine(level, pos) instanceof MEIOPartMachine me) return me.getMainNode().getNode();
        if (level.getBlockEntity(pos) instanceof IPartHost host) {
            var part = host.getPart(face);
            if (part != null && part.getGridNode() != null) return part.getGridNode();
            var cable = host.getPart(null);
            if (cable != null) return cable.getGridNode();
        }
        return GridHelper.getExposedNode(level, pos, face);
    }

    static void bind(ServerPlayer player, InteractionHand hand, BlockPos pos, Direction face) {
        ServerLevel level = player.serverLevel();
        if (!PatternNetworks.tool(player.getItemInHand(hand))
                || player.distanceToSqr(pos.getCenter()) > 64 || !mayRead(player, hand, level, pos)) {
            player.displayClientMessage(tr("phase.denied"), true);
            return;
        }
        if (node(level, pos, face) == null) {
            player.displayClientMessage(tr("bind.fail"), true);
            return;
        }
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", level.dimension().location().toString());
        tag.putLong("pos", pos.asLong());
        tag.putByte("face", (byte) face.get3DDataValue());
        player.getItemInHand(hand).getOrCreateTag().put(KEY, tag);
        player.getInventory().setChanged();
        PatternNetworks.selected(player, hand);
        player.displayClientMessage(tr("bind.ok", pos.toShortString()), true);
    }

    record Source(IGridNode node, PatternContainer owner, ServerLevel level, BlockPos pos, int side,
                  String name, InternalInventory inventory, Map<ResourceLocation, String> machines) {
        boolean readable(ServerPlayer player, InteractionHand hand, IGrid grid) {
            if (!mayRead(player, hand, level, pos) || node.getOwner() != owner || node.getGrid() != grid
                    || !node.isActive() || !owner.isVisibleInTerminal()) return false;
            if (owner instanceof MetaMachine) return machine(level, pos) == owner;
            var be = level.getBlockEntity(pos);
            return side < 0 ? be == owner : be instanceof IPartHost host && host.getPart(Direction.from3DDataValue(side)) == owner;
        }
    }

    static Source inspect(ServerPlayer player, InteractionHand hand, IGridNode node) {
        if (!(node.getOwner() instanceof PatternContainer owner) || !node.isActive()
                || owner.getClass().getName().equals("com.extendedae_plus.content.ae2.MirrorPatternProviderBlockEntity"))
            return null;
        ServerLevel level = node.getLevel();
        BlockPos pos;
        int side = -1;
        if (owner instanceof MetaMachine me) pos = me.getPos();
        else if (owner instanceof BlockEntity be) pos = be.getBlockPos();
        else if (owner instanceof AEBasePart part && part.getBlockEntity() != null && part.getSide() != null) {
            pos = part.getBlockEntity().getBlockPos();
            side = part.getSide().get3DDataValue();
        } else return null;
        if (!mayRead(player, hand, level, pos) || !owner.isVisibleInTerminal()) return null;
        var machines = new LinkedHashMap<ResourceLocation, String>();
        String name = "";
        if (owner instanceof MEPatternBufferPartMachine buffer) {
            if (buffer.getMainNode().getNode() != node) return null;
            name = buffer.getCustomName();
            for (BlockPos controller : ((MultiblockPartControllerPositionsAccessor) buffer).enhancedcore$getControllerPositions())
                if (mayRead(player, hand, level, controller)
                        && machine(level, controller) instanceof WorkableMultiblockMachine m && m.isFormed())
                    machines.putAll(types(m));
        } else if (owner instanceof PatternProviderLogicHost host) {
            for (Direction face : host.getTargets()) {
                BlockPos to = pos.relative(face);
                if (!mayRead(player, hand, level, to)) continue;
                MetaMachine adjacent = machine(level, to);
                if (adjacent != null && (!(adjacent instanceof WorkableMultiblockMachine multi) || multi.isFormed()))
                    machines.putAll(types(adjacent));
            }
        }
        if (name == null || name.isBlank()) {
            var icon = node.getVisualRepresentation();
            name = "#" + (icon != null ? icon.getId().toString() : "ae2:pattern_provider");
        }
        if (name.length() > 128) name = name.substring(0, 128);
        return new Source(node, owner, level, pos.immutable(), side, name, owner.getTerminalPatternInventory(), machines);
    }

    static Map<ResourceLocation, String> types(MetaMachine machine) {
        var result = new LinkedHashMap<ResourceLocation, String>();
        var types = machine instanceof WorkableMultiblockMachine m ? m.getRecipeTypes() : machine.getDefinition().getRecipeTypes();
        if (types != null) for (var type : types) if (type != null && type.registryName != null)
            result.put(type.registryName, machine.getDefinition().getId().toString());
        return result;
    }
}
