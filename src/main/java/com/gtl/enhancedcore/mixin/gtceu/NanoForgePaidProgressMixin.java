package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Own machine rendering must not depend on the setting for replacing third-party structures. */
@Mixin(value=RecipeLogic.class,remap=false,priority=1440)
public abstract class NanoForgePaidProgressMixin {
    @Inject(method="handleRecipeWorking",at=@At(value="FIELD",opcode=Opcodes.PUTFIELD,
            target="Lcom/gregtechceu/gtceu/api/machine/trait/RecipeLogic;totalContinuousRunningTime:J",
            shift=At.Shift.AFTER),require=1,allow=1)
    private void enhanced$nanoPaid(CallbackInfo ci) {
        NanoForgeSeriesMachine.paidAdvance(((RecipeLogic)(Object)this).getMachine());
    }
    @Inject(method="setStatus",at=@At("RETURN"),require=1)
    private void enhanced$nanoUnpaid(RecipeLogic.Status status,CallbackInfo ci) {
        if (status==RecipeLogic.Status.WAITING || status==RecipeLogic.Status.SUSPEND)
            NanoForgeSeriesMachine.quench(((RecipeLogic)(Object)this).getMachine());
    }
    @Inject(method="interruptRecipe",at=@At("RETURN"),require=1)
    private void enhanced$nanoInterrupt(CallbackInfo ci) {
        NanoForgeSeriesMachine.quench(((RecipeLogic)(Object)this).getMachine());
    }
}
