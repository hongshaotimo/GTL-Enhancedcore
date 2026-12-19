
package com.gtl.enhancedcore.mixin.gtladditions;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.FusionSeriesMachine;
import com.gtl.enhancedcore.common.structure.FusionDirectPayment;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.FakePlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** One ADD hook for both fusion lines. No change to other upgrade machines, activation math, or recipe operation. */
@Mixin(value = StructureTierTrait.class, remap = false, priority = 1150)
public abstract class FusionDirectUnlockMixin {
    @Shadow private int unlockedTier;
    @Shadow private long[] payment;
    @Unique private boolean fusion$paying;
    @Unique private long fusion$lastPaidTick = Long.MIN_VALUE;
    @Invoker("completeUnlock") protected abstract List<Component> fusion$completeUnlock(int stage);

    @Inject(method = "unlock", at = @At("HEAD"), cancellable = true, require = 1)
    private void fusion$directMaterials(Player actor, CallbackInfoReturnable<List<Component>> cir) {
        var trait = (StructureTierTrait) (Object) this;
        var originalMachine = trait.getMachine();
        if (!(originalMachine instanceof FusionSeriesMachine) && !(originalMachine instanceof CompressedFusionSeriesMachine))
            return;
        var machine = (com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine) originalMachine;
        if (!(actor instanceof ServerPlayer player) || player instanceof FakePlayer
                || !(machine.getLevel() instanceof ServerLevel world) || player.level() != world
                || !world.getServer().isSameThread() || !world.hasChunkAt(machine.getPos())
                || player.distanceToSqr(machine.getPos().getX()+.5, machine.getPos().getY()+.5, machine.getPos().getZ()+.5) > 64d) {
            cir.setReturnValue(fusion$error("invalid"));
            return;
        }
        long now = world.getGameTime();
        if (fusion$paying || fusion$lastPaidTick == now) {
            cir.setReturnValue(fusion$error("busy"));
            return;
        }
        int old = unlockedTier, next = old + 1;
        if (next > 5) { cir.setReturnValue(List.of()); return; }
        var lock = machine.getPatternLock();
        if (!lock.tryLock()) { cir.setReturnValue(fusion$error("busy")); return; }
        fusion$paying = true;
        try {
            boolean compressed = machine instanceof CompressedFusionSeriesMachine;
            var blocker = compressed ? ((CompressedFusionSeriesMachine) machine).unlockBlocker(player)
                    : ((FusionSeriesMachine) machine).unlockBlocker(player);
            if (blocker != null) { cir.setReturnValue(List.of(blocker)); return; }
            if (!machine.checkPattern() || unlockedTier != old || trait.getStructureTier() != old) {
                cir.setReturnValue(fusion$error("invalid"));
                return;
            }
            var req = trait.requirement(next);
            if (req == null || !req.getConditions().stream().allMatch(c ->
                    c.test((com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine) machine))) {
                cir.setReturnValue(fusion$error("invalid"));
                return;
            }
            var check = player.isCreative() ? null : FusionDirectPayment.plan(player, trait, req.getCosts(), next);
            if (check != null && check.problem() != null) {
                cir.setReturnValue(List.of(check.problem()));
                return;
            }
            var debit = check == null ? null : check.plan();
            long[] priorPayment = java.util.Arrays.copyOf(payment, payment.length);
            List<Component> result;
            try {
                if (debit != null) debit.debit();
                // Creative bypasses the bill only, not formation, adjacency, or the native transition.
                result = fusion$completeUnlock(next);
                if (unlockedTier != next || payment.length != 0)
                    throw new IllegalStateException("ADD did not commit exactly one tier");
            } catch (RuntimeException error) {
                unlockedTier = old;
                payment = priorPayment;
                try {
                    if (debit != null) debit.rollback();
                } catch (RuntimeException rollbackError) {
                    error.addSuppressed(rollbackError);
                }
                trait.onChanged();
                if (debit != null) debit.sync();
                GTLEnhancedcore.LOGGER.error("Fusion stage {} direct payment canceled at {}", next, machine.getPos(), error);
                cir.setReturnValue(fusion$error("unreliable"));
                return;
            }
            fusion$lastPaidTick = now;
            if (debit != null) debit.sync();
            cir.setReturnValue(result);
        } finally {
            fusion$paying = false;
            lock.unlock();
        }
    }

    @Inject(method = "activate", at = @At("HEAD"), cancellable = true, require = 1)
    private void fusion$existingActivationChecks(BlockPos origin,
            CallbackInfoReturnable<StructureTierTrait.Activation> cir) {
        var machine = ((StructureTierTrait) (Object) this).getMachine();
        Component blocker;
        if (machine instanceof FusionSeriesMachine series) blocker = series.activationBlocker();
        else if (machine instanceof CompressedFusionSeriesMachine series) blocker = series.activationBlocker();
        else return;
        if (blocker != null) cir.setReturnValue(new StructureTierTrait.Activation(List.of(blocker), List.of(), List.of()));
    }

    @Unique private static List<Component> fusion$error(String key) {
        return List.of(Component.translatable("gui.gtl_enhancedcore.fusion_direct." + key));
    }
}
