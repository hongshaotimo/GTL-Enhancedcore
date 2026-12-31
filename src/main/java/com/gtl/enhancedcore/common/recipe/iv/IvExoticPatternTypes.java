package com.gtl.enhancedcore.common.recipe.iv;

import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ExoticChemicalComplex;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** The complex runs the real large-reactor copy, not a second global pool of chemical recipes. */
public final class IvExoticPatternTypes {
    private IvExoticPatternTypes() {}

    public static Set<ResourceLocation> published(WorkableMultiblockMachine machine, MEPatternBufferPartMachine buffer) {
        if (!(machine instanceof ExoticChemicalComplex complex))
            return Arrays.stream(machine.getDefinition().getRecipeTypes()).map(t -> t.registryName).collect(Collectors.toSet());
        var type = complex.getUnitRecipeType(buffer);
        if (type == null) return Set.of();
        return type == GTRecipeTypes.LARGE_CHEMICAL_RECIPES
                ? Set.of(type.registryName, GTRecipeTypes.CHEMICAL_RECIPES.registryName) : Set.of(type.registryName);
    }

    static Set<ResourceLocation> forOrder(WorkableMultiblockMachine machine, MEPatternBufferPartMachine buffer,
                                            Set<ResourceLocation> declared) {
        if (!declared.contains(GTRecipeTypes.CHEMICAL_RECIPES.registryName)
                || !(machine instanceof ExoticChemicalComplex complex)
                || complex.getUnitRecipeType(buffer) != GTRecipeTypes.LARGE_CHEMICAL_RECIPES) return declared;
        var aliases = new HashSet<>(declared);
        aliases.add(GTRecipeTypes.LARGE_CHEMICAL_RECIPES.registryName);
        return Set.copyOf(aliases);
    }

    static Set<ResourceLocation> forReference(MEPatternBufferPartMachine buffer, Set<ResourceLocation> declared) {
        return declared.contains(GTRecipeTypes.CHEMICAL_RECIPES.registryName)
                ? forOrder(IvBuffers.controller(buffer),buffer,declared) : declared;
    }
}
