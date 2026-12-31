package com.gtl.enhancedcore.common.grid;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.hepdd.gtmthings.utils.TeamUtil;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.Protection;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

public final class GridAccess {
    private GridAccess() {}
    public interface Positions { Set<BlockPos> enhanced$controllers(); }

    public static MetaMachine at(ServerLevel level, BlockPos pos) {
        if (level == null) return null;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var value = MetaMachine.getMachine(chunk, pos);
        return value != null && !value.getHolder().getSelf().isRemoved() ? value : null;
    }

    public static boolean visible(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (level == null || !player.isAlive() || player.isSpectator() || !level.getWorldBorder().isWithinBounds(pos))
            return false;
        var claims = FTBChunksAPI.api().getManager();
        if (level == player.serverLevel() && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null)
            return level.mayInteract(player, pos)
                    && !claims.shouldPreventInteraction(player, InteractionHand.MAIN_HAND, pos, Protection.INTERACT_BLOCK, null);
        // FTB's interaction callback uses the player's current level and may read a block state.
        // Remote or unloaded claims are resolved by dimension, without the whitelist lookup.
        var claim = claims.getChunk(new ChunkDimPos(level, pos));
        return claim == null || claims.getBypassProtection(player.getUUID())
                || claim.getTeamData().getTeam().getMembers().contains(player.getUUID());
    }

    static boolean session(ServerPlayer player, MetaMachine machine) {
        return player.containerMenu instanceof ModularUIContainer ui && ui.getModularUI().holder == machine
                && machine.getLevel() == player.serverLevel() && (player.distanceToSqr(machine.getPos().getCenter()) <= 64
                || com.gtl.enhancedcore.common.ordertrace.TraceSessions.authorized(player, machine))
                && at(player.serverLevel(), machine.getPos()) == machine
                && visible(player, player.serverLevel(), machine.getPos());
    }

    static boolean member(ServerPlayer player, UUID owner) {
        return player.getUUID().equals(owner) || TeamUtil.getTeamUUID(player.getUUID()).equals(owner);
    }

    public static List<MetaMachine> controllers(MetaMachine part) {
        if (!(part instanceof Positions positions) || !(part.getLevel() instanceof ServerLevel level)) return List.of();
        var found = new ArrayList<MetaMachine>();
        for (var pos : positions.enhanced$controllers()) {
            var machine = at(level, pos);
            if (machine instanceof IMultiController c && c.isFormed() && c.getParts().contains(part)) found.add(machine);
        }
        found.sort(Comparator.comparing(MetaMachine::getPos));
        return found;
    }
}
