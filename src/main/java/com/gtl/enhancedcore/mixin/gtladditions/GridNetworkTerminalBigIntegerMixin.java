package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.recipe.GridEnergyRecipeInput;
import com.gtl.enhancedcore.common.recipe.GridNetworkTerminalPayment;
import com.gtladd.gtladditions.common.machine.multiblock.part.WirelessEnergyNetworkTerminalPartMachineBase;
import com.gtladd.gtladditions.common.machine.trait.NetworkEnergyContainer;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import java.math.BigInteger;
import com.gtl.enhancedcore.common.grid.GridFlow;
import com.gtl.enhancedcore.common.grid.GridGuard;
import java.util.List;
import java.util.UUID;
import org.gtlcore.gtlcore.utils.datastructure.Int128;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps wireless terminal recipe input accounting in the BigInteger network ledger. */
@Pseudo
@Mixin(value = NetworkEnergyContainer.class, remap = false)
public abstract class GridNetworkTerminalBigIntegerMixin implements GridEnergyRecipeInput {
    @Unique private static final BigInteger enhancedcore$INT128_MAX = Int128.MAX_VALUE.toBigInteger();

    @Shadow private Int128 energyInputPerSec;

    @Shadow public abstract WirelessEnergyNetworkTerminalPartMachineBase getMachine();

    @Shadow public abstract IO getHandlerIO();

    @Override public UUID gridEnergyOwner() { return getMachine().getUUID(); }
    @Override public boolean gridEnergyConnected() {
        return getHandlerIO() == IO.IN && getMachine().getUUID() != null;
    }

    @Override public boolean gridEnergyUnboundedPower() { return true; }

    @Override public BigInteger gridEnergyAvailable() {
        UUID owner = getMachine().getUUID();
        return getHandlerIO() == IO.IN && owner != null
                ? WirelessEnergyManager.getUserEU(owner).max(BigInteger.ZERO) : BigInteger.ZERO;
    }

    @Override public boolean gridEnergyTransfer(BigInteger delta) {
        if (getHandlerIO() != IO.IN) return false;
        var machine = getMachine();
        UUID owner = machine.getUUID();
        return owner != null && enhancedcore$applyNetworkTransfer(machine, owner, delta);
    }

    @Unique
    private boolean enhancedcore$applyNetworkTransfer(WirelessEnergyNetworkTerminalPartMachineBase machine,
            UUID owner, BigInteger delta) {
        if (!WirelessEnergyManager.addEUToGlobalEnergyMap(owner, delta, machine)) return false;
        // Debits count as input; a positive refund reverses input, not output.
        BigInteger tracked = energyInputPerSec.toBigInteger().max(BigInteger.ZERO)
                .subtract(delta).max(BigInteger.ZERO).min(enhancedcore$INT128_MAX);
        energyInputPerSec.set(Int128.fromBigInteger(tracked));
        return true;
    }

    @Inject(method = "handleRecipeInner", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void enhancedcore$handleBigIntegerNetworkInput(IO io, GTRecipe recipe, List<Long> left,
            String slotName, boolean simulate, CallbackInfoReturnable<List<Long>> cir) {
        if (io != IO.IN) return;

        var machine = getMachine();
        UUID owner = machine.getUUID();
        if (owner == null) {
            cir.setReturnValue(left);
            return;
        }

        if (GridGuard.active(GridFlow.current())) {
            BigInteger due = BigInteger.ZERO;
            for (long eu : left) due = due.add(BigInteger.valueOf(eu));
            if (!GridFlow.preflight(GridFlow.current(), owner, due)) {
                cir.setReturnValue(left);
                return;
            }
        }
        GridNetworkTerminalPayment.Payment payment = GridNetworkTerminalPayment.plan(
                left, WirelessEnergyManager.getUserEU(owner), simulate);
        if (!payment.valid()) {
            cir.setReturnValue(left);
            return;
        }

        if (!simulate && payment.withdrawn().signum() > 0
                && !enhancedcore$applyNetworkTransfer(machine, owner, payment.withdrawn().negate())) {
            cir.setReturnValue(left);
            return;
        }
        cir.setReturnValue(payment.remaining());
    }
}
