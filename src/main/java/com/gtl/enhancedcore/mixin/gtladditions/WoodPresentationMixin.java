package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import com.gtl.enhancedcore.common.machine.Spq4Presentation;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passive observation of the actual ADD multi-recipe advance, only for wood and SP-Q4. */
@Mixin(targets = "com.gtladd.gtladditions.api.machine.logic.MutableRecipesLogic", remap = false)
public abstract class WoodPresentationMixin {
    @Inject(method = "handleMultipleRecipeWorking", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lcom/gtladd/gtladditions/api/machine/logic/MutableRecipesLogic;totalContinuousRunningTime:J",
            shift = At.Shift.AFTER), require = 1, allow = 1)
    private void enhanced$observePaidDistillation(CallbackInfo ci) {
        var machine = ((RecipeLogic) (Object) this).getMachine();
        var id = machine.getDefinition().getId();
        if (FactoryPresentation.WOOD.equals(id) || Spq4Presentation.target(id)) FactoryPresentation.worked(machine);
    }
}
