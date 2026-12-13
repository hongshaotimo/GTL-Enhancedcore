package com.gtl.enhancedcore.mixin.gtmadvancedhatch;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gtl.enhancedcore.common.registration.GridEnergyHatches;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "com.xingmot.gtmadvancedhatch.common.data.AHMachines", remap = false)
public abstract class GridEnergyHatchUlvMixin {
    @ModifyVariable(method = "registerNetEnergyHatch", at = @At("HEAD"), argsOnly = true, require = 1)
    private static int[] enhancedcore$includeUlv2A(int[] tiers, IO direction, int amperage, PartAbility ability, int[] originalTiers) {
        return amperage == 2 && tiers[0] == GTValues.LV ? GTValues.tiersBetween(GTValues.ULV, GTValues.MAX) : tiers;
    }

    @ModifyVariable(method = "registerNetLaserHatch", at = @At("HEAD"), argsOnly = true, require = 1)
    private static int[] enhancedcore$matchAddLaserTiers(int[] tiers, IO direction, int amperage, PartAbility ability, int[] originalTiers) {
        return (amperage == 16777216 || amperage == 67108864) && GridEnergyHatches.hasAddLaserTiers()
                ? GTValues.tiersBetween(GTValues.IV, GTValues.MAX) : tiers;
    }
}
