package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.recipe.lookup.MapItemStackNBTIngredient;
import net.minecraftforge.common.crafting.StrictNBTIngredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = MapItemStackNBTIngredient.class, remap = false)
public interface CircuitSearchKeyAccessor {
    @Accessor("nbtIngredient")
    StrictNBTIngredient enhancedcore$circuitIngredient();
}
