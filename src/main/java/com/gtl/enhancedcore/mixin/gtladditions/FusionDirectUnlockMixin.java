// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.FusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.ore.OreCenterMachine;
import com.gtl.enhancedcore.common.structure.FusionDirectPayment;
import com.gtl.enhancedcore.common.structure.SeriesUpgradeGate;
import com.gtl.enhancedcore.common.structure.FusionDirectPayment.Checked;
import com.gtl.enhancedcore.common.structure.FusionDirectPayment.Plan;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
import com.gtladd.gtladditions.api.machine.feature.TierCondition;
import com.gtladd.gtladditions.api.machine.feature.TierRequirement;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait.Activation;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.locks.Lock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {StructureTierTrait.class},
    remap = false,
    priority = 1150
)
public abstract class FusionDirectUnlockMixin {
    @Shadow
    private int unlockedTier;
    @Shadow
    private long[] payment;
    @Unique
    private boolean fusion$paying;
    @Unique
    private long fusion$lastPaidTick = Long.MIN_VALUE;

    @Invoker("completeUnlock")
    protected abstract List<Component> fusion$completeUnlock(int var1);

    @Inject(
        method = {"unlock"},
        at = {@At("HEAD")},
        cancellable = true,
        require = 1
    )
    private void fusion$directMaterials(Player actor, CallbackInfoReturnable<List<Component>> cir) {
        StructureTierTrait trait = (StructureTierTrait)(Object)this;
        MetaMachine originalMachine = trait.getMachine();
        if (SeriesUpgradeGate.owns(originalMachine)) {
            MultiblockControllerMachine machine = (MultiblockControllerMachine)originalMachine;
            Component actorIssue = SeriesUpgradeGate.actor(actor, machine);
            if (actorIssue != null) {
                cir.setReturnValue(List.of(actorIssue));
            } else {
                ServerPlayer player = (ServerPlayer)actor;
                ServerLevel world = (ServerLevel)machine.getLevel();
                long now = world.getGameTime();
                if (!this.fusion$paying && this.fusion$lastPaidTick != now) {
                    int old = this.unlockedTier;
                    int next = old + 1;
                    if (next > trait.getLayout().getMaxTier()) {
                        cir.setReturnValue(List.of());
                    } else {
                        Lock lock = machine.getPatternLock();
                        if (!lock.tryLock()) {
                            cir.setReturnValue(fusion$error("busy"));
                        } else {
                            this.fusion$paying = true;

                            try {
                                Component blocker = SeriesUpgradeGate.state(machine, old);
                                if (blocker == null) {
                                    blocker = SeriesUpgradeGate.fusionGeometry(machine, old);
                                }

                                if (blocker != null) {
                                    cir.setReturnValue(List.of(blocker));
                                    return;
                                }

                                if (this.unlockedTier != old || trait.getStructureTier() != old) {
                                    cir.setReturnValue(List.of(SeriesUpgradeGate.message("previous", old, trait.getStructureTier())));
                                    return;
                                }

                                TierRequirement req = trait.requirement(next);
                                if (req == null) {
                                    cir.setReturnValue(List.of(SeriesUpgradeGate.message("bill")));
                                    return;
                                }

                                IStructureTierMachine tm = (IStructureTierMachine)machine;
                                Iterator check = req.getConditions().iterator();

                                TierCondition cond;
                                do {
                                    if (!check.hasNext()) {
                                        Checked checkx = player.isCreative() ? null : FusionDirectPayment.plan(player, trait, req.getCosts(), next);
                                        if (checkx != null && checkx.problem() != null) {
                                            cir.setReturnValue(List.of(checkx.problem()));
                                            return;
                                        }

                                        Plan debit = checkx == null ? null : checkx.plan();
                                        long[] priorPayment = Arrays.copyOf(this.payment, this.payment.length);

                                        List<Component> result;
                                        try {
                                            if (debit != null) {
                                                debit.debit();
                                            }

                                            result = this.fusion$completeUnlock(next);
                                            if (this.unlockedTier != next || this.payment.length != 0) {
                                                throw new IllegalStateException("ADD did not commit exactly one tier");
                                            }
                                        } catch (RuntimeException var28) {
                                            this.unlockedTier = old;
                                            this.payment = priorPayment;

                                            try {
                                                if (debit != null) {
                                                    debit.rollback();
                                                }
                                            } catch (RuntimeException var27) {
                                                var28.addSuppressed(var27);
                                            }

                                            trait.onChanged();
                                            if (debit != null) {
                                                debit.sync();
                                            }

                                            GTLEnhancedcore.LOGGER
                                                .error("Fusion stage {} direct payment canceled at {}", new Object[]{next, machine.getPos(), var28});
                                            cir.setReturnValue(fusion$error("unreliable"));
                                            return;
                                        }

                                        this.fusion$lastPaidTick = now;
                                        if (debit != null) {
                                            debit.sync();
                                        }

                                        cir.setReturnValue(result);
                                        return;
                                    }

                                    cond = (TierCondition)check.next();
                                } while (cond.test(tm));

                                cir.setReturnValue(List.of(cond.describe(tm)));
                            } finally {
                                this.fusion$paying = false;
                                lock.unlock();
                            }
                        }
                    }
                } else {
                    cir.setReturnValue(fusion$error("busy"));
                }
            }
        }
    }

    @Inject(
        method = {"activate"},
        at = {@At("HEAD")},
        cancellable = true,
        require = 1
    )
    private void fusion$existingActivationChecks(BlockPos origin, CallbackInfoReturnable<Activation> cir) {
        MetaMachine machine = ((StructureTierTrait)(Object)this).getMachine();
        Component blocker;
        if (machine instanceof FusionSeriesMachine series) {
            blocker = series.activationBlocker();
        } else if (machine instanceof CompressedFusionSeriesMachine series) {
            blocker = series.activationBlocker();
        } else {
            if (!(machine instanceof OreCenterMachine o)) {
                return;
            }

            blocker = SeriesUpgradeGate.state(o, o.getStructureTierTrait().getStructureTier());
        }

        if (blocker != null) {
            cir.setReturnValue(new Activation(List.of(blocker), List.of(), List.of()));
        }
    }

    @Unique
    private static List<Component> fusion$error(String key) {
        return List.of(Component.translatable("gui.gtl_enhancedcore.fusion_direct." + key));
    }
}
