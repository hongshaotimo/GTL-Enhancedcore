package com.gtl.enhancedcore.common.data.machine;

import com.gregtechceu.gtceu.api.GTValues;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.registration.GridEnergyHatches;
import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;

import static com.gregtechceu.gtceu.common.data.GTRecipeTypes.ASSEMBLER_RECIPES;

/** Recipes for the existing EV grid variants whose wired recipes GTLCore omits. */
public final class GridLaserHatchRecipeLoader {
    private GridLaserHatchRecipeLoader() {}

    public static void registerRecipes(Consumer<FinishedRecipe> provider) {
        if (!GridEnergyHatches.enabled()) return;
        var diamondLenses = TagKey.create(Registries.ITEM, new ResourceLocation("forge", "lenses/diamond"));
        var hull = item("ev_machine_hull");
        var pump = item("iv_electric_pump");
        var sensor = item("iv_sensor");
        var emitter = item("iv_emitter");
        var diamondLens = item("diamond_lens");
        int[] amperages = {256, 1024, 4096, 16384, 65536, 262144, 1048576, 4194304};
        for (int index = 0; index < amperages.length; index++) {
            int count = 1 << index;
            boolean taggedLens = index < 3;
            String cableSize = index == 1 ? "double" : index == 2 ? "quadruple" : "single";
            var cable = item("platinum_" + cableSize + "_cable");
            for (boolean source : new boolean[]{false, true}) {
                String direction = source ? "source" : "target";
                String stem = "ev_" + amperages[index] + "a_";
                if (ForgeRegistries.ITEMS.containsKey(new ResourceLocation("gtceu", stem + "laser_" + direction + "_hatch"))) continue;
                String output = stem + "net_laser_" + direction + "_hatch";
                var builder = ASSEMBLER_RECIPES.recipeBuilder(GTLEnhancedcore.id(output)).inputItems(hull);
                if (taggedLens) builder.inputItems(diamondLenses, count);
                else builder.inputItems(diamondLens, count);
                // Use the IV material curve and voltage gate; an EV hull keeps the two grid outputs unambiguous.
                builder.inputItems(source == taggedLens ? sensor : emitter, count)
                        .inputItems(pump, count)
                        .inputItems(cable, 4)
                        .circuitMeta(index + 1)
                        .outputItems(ForgeRegistries.ITEMS.getValue(new ResourceLocation(GridEnergyHatches.GRID_MOD, output)))
                        .EUt(GTValues.VA[GTValues.IV])
                        .duration(60 * count)
                        .save(provider);
            }
        }
    }

    private static Item item(String path) {
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation("gtceu", path));
    }
}
