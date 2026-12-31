package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.recipe.Dt3RecipeTypes;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GTLRecipeTypes.class, remap = false)
public abstract class Dt3RecipeRegistrationMixin {
    // GTCEu freezes its recipe type registry before machine definitions are built.
    @Inject(method = "<clinit>", at = @At("RETURN"), require = 1)
    private static void dt3$register(CallbackInfo ci) {
        Dt3RecipeTypes.register();
    }
}
