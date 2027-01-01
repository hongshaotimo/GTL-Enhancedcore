// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.FusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.common.machine.ore.OreCenterMachine;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.FakePlayer;

public final class SeriesUpgradeGate {
    private SeriesUpgradeGate() {
    }

    public static Component message(String reason, Object... args) {
        return Component.translatable("gui.gtl_enhancedcore.series_upgrade." + reason, args);
    }

    public static boolean owns(Object m) {
        return m instanceof FusionSeriesMachine
            || m instanceof CompressedFusionSeriesMachine
            || m instanceof NanoForgeSeriesMachine
            || m instanceof OreCenterMachine;
    }

    public static Component actor(Player p, MultiblockControllerMachine m) {
        if (!(p instanceof ServerPlayer sp && !(p instanceof FakePlayer) && !sp.isSpectator() && sp.isAlive())) {
            return message("player");
        } else if (!(
            m.getLevel() instanceof ServerLevel w
                && p.level() == w
                && w.getServer().isSameThread()
                && w.hasChunkAt(m.getPos())
                && MetaMachine.getMachine(w, m.getPos()) == m
        )) {
            return message("stale");
        } else if (p.distanceToSqr(m.getPos().getX() + 0.5, m.getPos().getY() + 0.5, m.getPos().getZ() + 0.5) > 64.0) {
            return message("distance");
        } else {
            return !w.mayInteract(p, m.getPos()) ? message("protected") : null;
        }
    }

    public static Component idle(RecipeLogic logic) {
        if (logic.isWorking()) {
            return message("working");
        } else if (logic.isWaiting()) {
            return message("waiting");
        } else {
            return !logic.isSuspend() || logic.getMaxProgress() <= 0 && !logic.isActive() ? null : message("paused");
        }
    }

    public static Component state(MultiblockControllerMachine m, int expected) {
        StructureTierTrait trait = ((IStructureTierMachine)m).getStructureTierTrait();
        if (m.isFormed() && !m.isInValid() && !m.getMultiblockState().hasError()) {
            if (trait.getStructureTier() != expected) {
                return message("previous", expected, trait.getStructureTier());
            } else if (m instanceof FusionSeriesMachine f) {
                return !f.operational() ? message("fusion_power") : idle(f.getRecipeLogic());
            } else if (m instanceof CompressedFusionSeriesMachine f) {
                return !f.operational() ? message("fusion_power") : idle(f.getRecipeLogic());
            } else if (m instanceof NanoForgeSeriesMachine n) {
                return !n.operational() ? message("formation") : idle(n.getRecipeLogic());
            } else if (m instanceof OreCenterMachine o) {
                return o.upgradeBusy() ? message("ore_pending") : null;
            } else {
                return message("stale");
            }
        } else {
            return message("formation");
        }
    }

    public static Component fusionGeometry(MultiblockControllerMachine m, int stage) {
        if (!(m instanceof FusionSeriesMachine) && !(m instanceof CompressedFusionSeriesMachine)) {
            return null;
        } else {
            Level world = m.getLevel();
            StructureTierTrait trait = ((IStructureTierMachine)m).getStructureTierTrait();
            MultiblockState state = new MultiblockState(world, m.getPos());
            boolean flip = m.isFlipped();
            if (!trait.getLayout().getBase().checkPatternAt(state, m.getPos(), m.getFrontFacing(), m.getUpwardsFacing(), flip, false)) {
                if (state.error == MultiblockState.UNLOAD_ERROR) {
                    return message("unloaded");
                } else {
                    BlockPos pos = state.getPos();
                    return message("physical", pos == null ? m.getPos().toShortString() : pos.toShortString());
                }
            } else {
                int found = m instanceof FusionSeriesMachine f
                    ? FusionSeriesPattern.present(f, stage, flip)
                    : CompressedFusionSeriesPattern.present((CompressedFusionSeriesMachine)m, stage, flip);
                if (found < 0) {
                    return message("unloaded");
                } else if (found < stage) {
                    return message("expansion", stage);
                } else {
                    boolean energy = m instanceof FusionSeriesMachine fx
                        ? FusionSeriesPattern.acceptsEnergy(fx, stage, flip)
                        : CompressedFusionSeriesPattern.acceptsEnergy((CompressedFusionSeriesMachine)m, stage, flip);
                    return energy ? null : message("fusion_power");
                }
            }
        }
    }
}
