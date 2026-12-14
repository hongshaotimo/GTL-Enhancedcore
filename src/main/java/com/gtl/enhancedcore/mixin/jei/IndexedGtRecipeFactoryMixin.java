package com.gtl.enhancedcore.mixin.jei;

import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeTypeCategory;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeWrapper;
import org.spongepowered.asm.mixin.Mixin;

/** The late binding also sees the registered GTLCore factory. */
@Mixin(value = {GTRecipeTypeCategory.class, GTRecipeWrapper.class}, remap = false, priority = 100)
public abstract class IndexedGtRecipeFactoryMixin {}
