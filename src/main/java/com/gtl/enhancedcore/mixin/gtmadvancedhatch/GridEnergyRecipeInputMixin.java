package com.gtl.enhancedcore.mixin.gtmadvancedhatch;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableEnergyContainer;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.recipe.GridEnergyRecipeInput;
import com.gtl.enhancedcore.common.recipe.GridRecipePayment;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import java.math.BigInteger;
import com.gtl.enhancedcore.common.grid.GridFlow;
import com.gtl.enhancedcore.common.grid.GridGuard;
import java.util.List;
import java.util.UUID;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Both ordinary and adaptive grid inputs use these two container implementations. */
@Pseudo
@Mixin(targets = {
        "com.xingmot.gtmadvancedhatch.api.NoConsumeNotifiabbleEnergyContainer",
        "com.xingmot.gtmadvancedhatch.api.NoConsumeNotifiabbleLaserContainer"
}, remap = false)
public abstract class GridEnergyRecipeInputMixin extends NotifiableEnergyContainer implements GridEnergyRecipeInput {
    @Shadow(remap = false) public UUID owner_uuid;

    protected GridEnergyRecipeInputMixin(MetaMachine machine, long capacity, long inputVoltage,
                                        long inputAmperage, long outputVoltage, long outputAmperage) {
        super(machine, capacity, inputVoltage, inputAmperage, outputVoltage, outputAmperage);
    }

    /**
     * Adaptive input ports reserve an input socket even while their terminal is offline.
     * GT constructs the controller capability table once, during formation. The mutable
     * container defaults to IO.NONE until its terminal supplies voltage; without this
     * stable direction it is omitted (or indexed as NONE) and later voltage refreshes
     * cannot find the recovered input. Use the native port ID, never a guessed voltage.
     */
    @Unique private boolean enhancedcore$isAdaptiveEnergyInput() {
        return "gtmadvancedhatch:adaptive_net_energy_input_hatch".equals(getMachine().getDefinition().getId().toString());
    }

    @Override public IO getHandlerIO() {
        return enhancedcore$isAdaptiveEnergyInput() ? IO.IN : super.getHandlerIO();
    }
    @Override public Object gridEnergyAccountKey() {
        return owner_uuid == null ? this : GridFlow.account(owner_uuid);
    }
    @Override public UUID gridEnergyOwner() { return owner_uuid; }
    @Override public boolean gridEnergyConnected() {
        return owner_uuid != null && getInputVoltage() > 0 && getInputAmperage() > 0;
    }

    @Override public BigInteger gridEnergyAvailable() {
        return gridEnergyConnected() ? WirelessEnergyManager.getUserEU(owner_uuid).max(BigInteger.ZERO) : BigInteger.ZERO;
    }

    @Override public boolean gridEnergyTransfer(BigInteger delta) {
        return owner_uuid != null && WirelessEnergyManager.addEUToGlobalEnergyMap(owner_uuid, delta, getMachine());
    }

    @Inject(method = "handleRecipeInner", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void enhancedcore$payFromGrid(IO io, GTRecipe recipe, List<Long> left, String slotName,
                                        boolean simulate, CallbackInfoReturnable<List<Long>> cir) {
        if (io != IO.IN) return;
        // A disconnected adaptive port stays discoverable, but is never an energy source.
        if (enhancedcore$isAdaptiveEnergyInput() && !gridEnergyConnected()) {
            cir.setReturnValue(left);
            return;
        }
        if (owner_uuid == null) return;
        if (gridEnergyConnected() && GridGuard.active(GridFlow.current())) {
            BigInteger due = BigInteger.ZERO;
            for (long eu : left) due = due.add(BigInteger.valueOf(eu));
            if (!GridFlow.preflight(GridFlow.current(), owner_uuid, due)) {
                cir.setReturnValue(left);
                return;
            }
        }
        boolean paid = gridEnergyConnected() && GridRecipePayment.pay(left, simulate, this::gridEnergyAvailable,
                this::gridEnergyTransfer);
        // A failed grid debit must not fall back to a permanently full local cache.
        cir.setReturnValue(paid ? null : left);
    }
}

