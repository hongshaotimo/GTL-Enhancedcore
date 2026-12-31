package com.gtl.enhancedcore.common.builddesk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gtl.enhancedcore.common.performance.TerminalBuildTasks;
import com.gtl.enhancedcore.common.performance.TerminalDismantleTasks;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.Protection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.common.MinecraftForge;

public final class DeskAccess {
    public static boolean loaded(ServerLevel level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos)
                && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    public static boolean ready(ServerLevel level, BlockPos pos) {
        int x = pos.getX() & 15, z = pos.getZ() & 15;
        return loaded(level, pos) && (x != 0 || loaded(level, pos.west())) && (x != 15 || loaded(level, pos.east()))
                && (z != 0 || loaded(level, pos.north())) && (z != 15 || loaded(level, pos.south()));
    }

    public static boolean allowed(ServerPlayer p, BlockPos pos, boolean edit) {
        var level = p.serverLevel();
        if (!p.isAlive() || p.isSpectator() || p.hasDisconnected() || p.isRemoved()
                || !loaded(level,pos) || !level.getWorldBorder().isWithinBounds(pos)
                || !level.mayInteract(p,pos) || edit && (!p.mayBuild() || !p.mayUseItemAt(pos, Direction.UP,p.getMainHandItem()))) return false;
        var api = FTBChunksAPI.api();
        return api.isManagerLoaded() && !api.getManager().shouldPreventInteraction(p, InteractionHand.MAIN_HAND,
                pos, edit ? Protection.EDIT_BLOCK : Protection.INTERACT_BLOCK, null);
    }

    public static boolean breakable(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        if (!allowed(player,pos,true) || !ready(level,pos)) return false;
        var state = level.getBlockState(pos);
        return state.isAir() || !state.hasBlockEntity() && state.getDestroySpeed(level,pos) >= 0
                && !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level,pos,state,player))
                && loaded(level,pos) && level.getBlockState(pos) == state;
    }

    public static boolean same(ServerPlayer p, IMultiController c) {
        return c.self().getLevel() == p.level() && allowed(p,c.self().getPos(),false)
                && MetaMachine.getMachine(p.level(),c.self().getPos()) == c.self();
    }

    static boolean busy(ServerPlayer p, IMultiController c) {
        if (TerminalDismantleTasks.busy(p) || TerminalBuildTasks.busy(p,c)) return true;
        if (c instanceof IRecipeLogicMachine m) {
            var logic = m.getRecipeLogic();
            if (m.isActive() || m.getProgress()>0 || logic.isWaiting() || logic.isWorking()
                    || logic.getDuration()>0 && logic.getLastRecipe()!=null) return true;
            if (logic instanceof com.gtl.enhancedcore.common.recipe.iv.IvRecipeLogic iv)
                return iv.getRunningTasks()>0 || iv.getQueuedTasks()>0;
            if (logic instanceof com.gtl.enhancedcore.common.machine.dt3.Dt3Logic dt3) return dt3.hasWork();
        }
        return false;
    }
}
