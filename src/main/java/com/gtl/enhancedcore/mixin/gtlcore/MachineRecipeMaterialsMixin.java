package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.recipe.SpaceRecipeMaterials;
import java.util.function.Supplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(targets = "org.gtlcore.gtlcore.data.recipe.MachineRecipe", remap = false)
public abstract class MachineRecipeMaterialsMixin {
    @ModifyArg(method = "init", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;inputItems(Ljava/util/function/Supplier;I)Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;"), index = 0, require = 1)
    private static Supplier<?> enhancedcore$plate(Supplier<?> item) { return SpaceRecipeMaterials.material(item); }
}
