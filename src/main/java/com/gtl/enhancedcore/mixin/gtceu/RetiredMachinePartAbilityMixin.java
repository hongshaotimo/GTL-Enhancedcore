package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gtl.enhancedcore.common.registration.GridEnergyHatches;
import com.gtl.enhancedcore.common.registration.RetiredMachines;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Retired interface shells must never be selectable as structural parts. */
@Mixin(value = PartAbility.class, remap = false)
public abstract class RetiredMachinePartAbilityMixin {
    @Inject(method = "register", at = @At("HEAD"), cancellable = true, require = 1)
    private void retired$noAbility(int tier, Block block, CallbackInfo ci) {
        // Definition ID is already available before the block registry callback.
        if (block instanceof com.gregtechceu.gtceu.api.block.IMachineBlock machine
                && RetiredMachines.contains(machine.getDefinition().getId().toString())) ci.cancel();
    }

    @Inject(method = "register", at = @At("TAIL"), require = 1)
    private void enhancedcore$gridSubstationAbility(int tier, Block block, CallbackInfo ci) {
        if (!(block instanceof com.gregtechceu.gtceu.api.block.IMachineBlock machine)) return;
        var id = machine.getDefinition().getId();
        if (!id.getNamespace().equals(GridEnergyHatches.GRID_MOD)) return;
        var ability = (PartAbility) (Object) this;
        if (ability == PartAbility.INPUT_ENERGY && id.getPath().endsWith("_64a_net_energy_input_hatch")) {
            PartAbility.SUBSTATION_INPUT_ENERGY.register(tier, block);
        } else if (ability == PartAbility.OUTPUT_ENERGY && id.getPath().endsWith("_64a_net_energy_output_hatch")) {
            PartAbility.SUBSTATION_OUTPUT_ENERGY.register(tier, block);
        }
    }
}
