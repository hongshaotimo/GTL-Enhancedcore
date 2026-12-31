package com.gtl.enhancedcore.mixin.faulthistory;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.common.faulthistory.FaultSignals;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe the underlying GT work method. No simulated IO or second execution. */
@Mixin(value = RecipeLogic.class, remap = false, priority = 850)
public abstract class WorkFaultMixin {
    @Unique private int fault$before;

    @Inject(method = "handleRecipeWorking", at = @At("HEAD"))
    private void fault$begin(CallbackInfo ci) {
        fault$before = ((RecipeLogic)(Object)this).getProgress();
    }
    @Inject(method = "handleRecipeWorking", at = @At("RETURN"))
    private void fault$end(CallbackInfo ci) {
        FaultSignals.ordinary((RecipeLogic)(Object)this, fault$before);
    }
    @Inject(method = "setWorkingEnabled", at = @At("RETURN"))
    private void fault$enabled(boolean value, CallbackInfo ci) {
        FaultSignals.switched((RecipeLogic)(Object)this);
    }
    @Inject(method = "setWaiting", at = @At("RETURN"))
    private void fault$waiting(net.minecraft.network.chat.Component reason, CallbackInfo ci) {
        var logic = (RecipeLogic)(Object)this;
        if (logic instanceof com.gtl.enhancedcore.common.recipe.ThreadLimitedRecipeLogic
                && logic.getDuration() > 0 && logic.getProgress() >= logic.getDuration()
                && reason != null && reason.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                && t.getKey().equals("gtl_enhancedcore.diagnostic.output"))
            FaultSignals.output(logic.machine, logic.getLastRecipe(), false);
    }
    @Inject(method = "setStatus", at = @At("RETURN"))
    private void fault$idle(RecipeLogic.Status value, CallbackInfo ci) {
        if (value == RecipeLogic.Status.IDLE) FaultSignals.idle((RecipeLogic)(Object)this);
    }
}
