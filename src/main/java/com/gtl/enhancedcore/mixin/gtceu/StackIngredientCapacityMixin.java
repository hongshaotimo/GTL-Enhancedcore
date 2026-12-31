package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Live stacks expand to a base key, tag keys and sometimes NBT keys. Recipe definitions stay unchanged. */
@Mixin(value = {ItemRecipeCapability.class, FluidRecipeCapability.class}, remap = false)
public abstract class StackIngredientCapacityMixin {
    @ModifyArg(method = "convertToMapIngredient(Ljava/lang/Object;)Ljava/util/List;", index = 0,
            at = @At(value = "INVOKE", ordinal = 0,
                    target = "Lit/unimi/dsi/fastutil/objects/ObjectArrayList;<init>(I)V"), require = 1, allow = 1)
    private int enhancedcore$stackCapacity(int capacity, @Local(argsOnly = true) Object input) {
        if (capacity != 1) return capacity;
        // Avoid growing through 1, 2, 3, 4 and 6 for common tagged materials.
        if (input instanceof ItemStack) return 6;
        if (input instanceof FluidStack) return 4;
        return capacity;
    }
}
