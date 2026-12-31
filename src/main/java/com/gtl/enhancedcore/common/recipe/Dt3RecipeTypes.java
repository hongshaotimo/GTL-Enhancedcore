package com.gtl.enhancedcore.common.recipe;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.Dt3Pattern;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;

import java.util.Arrays;

/** The recipe table is installed only when the DT-3 controller replaces the native forge. */
public final class Dt3RecipeTypes {
    public static final int BASE_HEAT = 32_000;
    private static GTRecipeType source;
    private static GTRecipeType hot;

    private Dt3RecipeTypes() {}

    public static GTRecipeType hot() {
        return hot;
    }

    public static void register() {
        if (Dt3Pattern.enabled(Dt3Pattern.ID) && hot == null) {
            source = GTLRecipeTypes.DIMENSIONALLY_TRANSCENDENT_PLASMA_FORGE_RECIPES;
            var id = GTLEnhancedcore.id("high_temperature_dimensional_smelting");
            var type = new GTRecipeType(id, "multiblock")
                    .setMaxIOSize(2, 2, 2, 2).setEUIO(IO.IN)
                    .setProgressBar(GuiTextures.PROGRESS_BAR_ARC_FURNACE, ProgressTexture.FillDirection.LEFT_TO_RIGHT)
                    .setSound(source.getSound())
                    .setUiBuilder(source.getRecipeUI()::appendJEIUI)
                    .setIconSupplier(() -> GTRegistries.MACHINES.get(Dt3Pattern.ID).asStack());
            source.getDataInfos().forEach(type::addDataInfo);
            GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, id, type);
            GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, id, new GTRecipeSerializer());
            GTRegistries.RECIPE_TYPES.register(id, type);
            hot = type;
        }
    }

    public static GTRecipeType[] mount(GTRecipeType[] types) {
        // Other consumers (e.g. Forge of the Antichrist) used to see both heat ranges.
        if (hot == null || types == null) return types;
        boolean dimensional = false;
        for (var type : types) {
            if (type == hot) return types;
            if (type == source) dimensional = true;
        }
        if (!dimensional) return types;
        var result = Arrays.copyOf(types, types.length + 1);
        result[types.length] = hot;
        return result;
    }

    public static GTRecipeType route(GTRecipeType type, CompoundTag data) {
        return hot != null && type == source && data != null && data.getInt("ebf_temp") > BASE_HEAT ? hot : type;
    }
}
