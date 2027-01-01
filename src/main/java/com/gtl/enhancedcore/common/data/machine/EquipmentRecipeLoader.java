// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.data.machine;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.recipe.EquipmentRecipeCatalog;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import net.minecraft.advancements.critereon.InventoryChangeTrigger.TriggerInstance;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;

public final class EquipmentRecipeLoader {
    private EquipmentRecipeLoader() {
    }

    public static void registerRecipes(Consumer<FinishedRecipe> provider) {
        List<EquipmentRecipeCatalog.Recipe> recipes;
        try (InputStreamReader reader = new InputStreamReader(
                Objects.requireNonNull(EquipmentRecipeLoader.class.getResourceAsStream("/data/gtl_enhancedcore/equipment_recipes.json")),
                StandardCharsets.UTF_8
            )) {
            recipes = EquipmentRecipeCatalog.read(reader);
        } catch (Exception var13) {
            throw new IllegalStateException("Cannot read bundled equipment recipes", var13);
        }

        recipes = recipes.stream().map(recipe -> recipe.resolveIngredients(EquipmentRecipeLoader::hasItem)).toList();
        validateItems(recipes);
        Set<String> covered = new HashSet<>();

        for (EquipmentRecipeCatalog.Recipe recipe : recipes) {
            if (!EquipmentRecipeCatalog.requiresEquipmentRecipe(recipe.output())) {
                throw new IllegalStateException("Recipe-exempt item must not have an equipment recipe: " + recipe.output());
            }

            Item output = requiredItem("gtl_enhancedcore:" + recipe.output());
            covered.add(recipe.output());
            if (!recipe.method().equals("crafting")) {
                GTRecipeType type = recipe.method().equals("assembler") ? GTRecipeTypes.ASSEMBLER_RECIPES : GTRecipeTypes.ASSEMBLY_LINE_RECIPES;
                GTRecipeBuilder builder = type.recipeBuilder(GTLEnhancedcore.id("equipment/" + recipe.output()))
                    .duration(recipe.duration())
                    .EUt(GTValues.VA[recipe.tier()])
                    .outputItems(new ItemStack(output));

                for (EquipmentRecipeCatalog.Ingredient ingredient : recipe.ingredients()) {
                    if (ingredient.tag()) {
                        builder.inputItems(TagKey.create(Registries.ITEM, new ResourceLocation(ingredient.id())), ingredient.count());
                    } else {
                        builder.inputItems(new ItemStack(requiredItem(ingredient.id()), ingredient.count()));
                    }
                }

                for (EquipmentRecipeCatalog.Fluid ingredientx : recipe.fluids()) {
                    Fluid fluid = ForgeRegistries.FLUIDS.getValue(new ResourceLocation(ingredientx.id()));
                    if (fluid == null || fluid == Fluids.EMPTY) {
                        throw new IllegalStateException("Missing recipe fluid " + ingredientx.id());
                    }

                    builder.inputFluids(FluidIngredient.of(ingredientx.amount(), fluid));
                }

                builder.save(provider);
            } else {
                ShapedRecipeBuilder builder = ShapedRecipeBuilder.shaped(RecipeCategory.MISC, output);
                recipe.pattern().forEach(builder::pattern);
                recipe.key().forEach((symbol, ingredientx) -> {
                    if (ingredientx.tag()) {
                        builder.define(symbol, TagKey.create(Registries.ITEM, new ResourceLocation(ingredientx.id())));
                    } else {
                        builder.define(symbol, requiredItem(ingredientx.id()));
                    }
                });
                builder.unlockedBy("has_bronze", TriggerInstance.hasItems(new ItemLike[]{requiredItem("gtceu:bronze_plate")}))
                    .save(provider, GTLEnhancedcore.id("equipment/" + recipe.output()));
            }
        }

        for (ResourceLocation id : ForgeRegistries.ITEMS.getKeys()) {
            if (id.getNamespace().equals("gtl_enhancedcore")
                && !covered.contains(id.getPath())
                && EquipmentRecipeCatalog.requiresEquipmentRecipe(id.getPath())) {
                throw new IllegalStateException("Registered item has no equipment recipe: " + id);
            }
        }

        GTLEnhancedcore.LOGGER.info("Registered {} staged equipment recipes", covered.size());
    }

    private static Item requiredItem(String id) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
        if (item != null && item != Items.AIR) {
            return item;
        } else {
            throw new IllegalStateException("Missing equipment recipe ingredient " + id);
        }
    }

    private static void validateItems(List<EquipmentRecipeCatalog.Recipe> recipes) {
        Set<String> required = new TreeSet<>();
        required.add("gtceu:bronze_plate");

        for (EquipmentRecipeCatalog.Recipe recipe : recipes) {
            required.add("gtl_enhancedcore:" + recipe.output());

            for (EquipmentRecipeCatalog.Ingredient ingredient : recipe.ingredients()) {
                if (!ingredient.tag()) {
                    required.add(ingredient.id());
                }
            }

            for (EquipmentRecipeCatalog.Ingredient ingredientx : recipe.key().values()) {
                if (!ingredientx.tag()) {
                    required.add(ingredientx.id());
                }
            }
        }

        List<String> missing = new ArrayList<>();

        for (String id : required) {
            if (!hasItem(id)) {
                missing.add(id);
            }
        }

        if (!missing.isEmpty()) {
            throw new IllegalStateException("Missing equipment recipe ingredients: " + missing);
        }
    }

    private static boolean hasItem(String id) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
        return item != null && item != Items.AIR;
    }
}
