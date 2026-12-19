package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.common.machine.EicV1Presentation;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import com.gtl.enhancedcore.common.machine.Spq4Presentation;
import com.gtl.enhancedcore.common.machine.NeutronY1Presentation;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RecipeLogic.class, remap = false, priority = 1450)
public abstract class FactoryPresentationRecipeMixin {
    // Both GTCEu and the installed GTLCore overwrite increment this after successful
    // tick IO and onWorking(). Start attempts, waiting and refused outputs are not pulses.
    @Inject(method = "handleRecipeWorking", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lcom/gregtechceu/gtceu/api/machine/trait/RecipeLogic;totalContinuousRunningTime:J",
            shift = At.Shift.AFTER), require = 1, allow = 1)
    private void enhanced$recordPaidWorkTick(CallbackInfo ci) {
        var machine = ((RecipeLogic) (Object) this).getMachine();
        FactoryPresentation.worked(machine);
        EicV1Presentation.advanced(machine);
        NeutronY1Presentation.advanced(machine);
    }

    @Inject(method = "setStatus", at = @At("RETURN"))
    private void enhanced$observeNeutronStatus(RecipeLogic.Status status, CallbackInfo ci) {
        if (status == RecipeLogic.Status.WAITING || status == RecipeLogic.Status.SUSPEND) {
            var machine = ((RecipeLogic) (Object) this).getMachine();
            NeutronY1Presentation.interrupt(machine, status == RecipeLogic.Status.SUSPEND);
            FactoryPresentation.stopFourthBatch(machine);
            Spq4Presentation.stop(machine);
            EicV1Presentation.stop(machine);
        }
    }

    @Inject(method = "interruptRecipe", at = @At("RETURN"))
    private void enhanced$cancelNeutronAfterInterruption(CallbackInfo ci) {
        var machine = ((RecipeLogic) (Object) this).getMachine();
        NeutronY1Presentation.interrupt(machine, false);
        FactoryPresentation.stopFourthBatch(machine);
        Spq4Presentation.stop(machine);
        EicV1Presentation.stop(machine);
    }
}
