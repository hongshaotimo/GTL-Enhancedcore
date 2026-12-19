package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.WoodTypeEntry;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.recipe.misc.WoodMachineRecipes;
import com.gtl.enhancedcore.common.integration.LegacyRecipeInputs;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.function.Consumer;
import net.minecraft.data.recipes.FinishedRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

/** Keep VanillaStandardRecipes' earlier, valid assembler entries instead of overwriting them with empty ones. */
@Mixin(value = WoodMachineRecipes.class, remap = false)
public abstract class HangingSignRecipesMixin {
    @WrapOperation(method = "registerWoodTypeRecipe",
            slice = @Slice(from = @At(value = "FIELD", target =
                    "Lcom/gregtechceu/gtceu/data/recipe/WoodTypeEntry;hangingSign:Lnet/minecraft/world/item/Item;")),
            at = @At(value = "INVOKE", ordinal = 0, target =
                    "Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;save(Ljava/util/function/Consumer;)V"),
            require = 0, allow = 1)
    private static void enhancedcore$hangingSign(GTRecipeBuilder builder, Consumer<FinishedRecipe> provider,
                                                Operation<Void> original, @Local(argsOnly = true) WoodTypeEntry wood) {
        if (LegacyRecipeInputs.GTCEU_144 && builder.recipeType == GTRecipeTypes.ASSEMBLER_RECIPES
                && builder.output.isEmpty() && builder.tickOutput.isEmpty()
                && "gtceu".equals(builder.id.getNamespace()) && wood.hangingSign != null
                && builder.id.getPath().equals(wood.woodName + "_hanging_sign")) {
            if ("minecraft".equals(wood.modid) && switch (wood.woodName) {
                case "oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "bamboo", "cherry",
                        "mangrove", "crimson", "warped" -> true;
                default -> false;
            }) return;
            // GT woods have no earlier recipe. Convert the one input sign to its hanging variant.
            if ("gtceu".equals(wood.modid) && ("rubber".equals(wood.woodName) || "treated".equals(wood.woodName))) {
                builder.outputItems(wood.hangingSign);
            }
        }
        original.call(builder, provider);
    }
}
