package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gtl.enhancedcore.common.recipe.C2RecipeDelta;
import java.util.function.Consumer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "org.gtlcore.gtlcore.integration.kjs.recipes.C2MachineRecipe", remap = false)
public abstract class C2MachineDeltaMixin {
    @Shadow @Final private GTRecipeBuilder builder;

    @Inject(method = "save", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$filter(Consumer<GTRecipeBuilder> sink, CallbackInfo ci) {
        if (!C2RecipeDelta.keep(builder)) ci.cancel();
    }

    @ModifyArg(method = "rocketFuel", at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/integration/kjs/recipes/C2MachineRecipe;fluid(Ljava/lang/String;J)Lcom/gregtechceu/gtceu/api/recipe/content/Content;"),
            index = 0, require = 1)
    private static String enhancedcore$fuel(String id) {
        return "ad_astra:cryo_fuel".equals(id) ? "kubejs:cryo_fuel" : id;
    }

    // The discarded T7 assembly and fragment variants still resolve their item arguments before save.
    @ModifyVariable(method = "item", at = @At("HEAD"), argsOnly = true, index = 0, require = 1)
    private static String enhancedcore$rocket(String id) {
        return com.gtl.enhancedcore.common.recipe.SpaceRecipeMaterials.resolve(id);
    }
}
