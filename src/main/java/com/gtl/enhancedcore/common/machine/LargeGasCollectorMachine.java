package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.gui.fancy.IFancyConfigurator;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.common.recipe.ThreadLimitedRecipeLogic;
import com.gtladd.gtladditions.api.machine.multiblock.GTLAddWorkableElectricMultipleRecipesMachine;

/** ADD multi-recipe batches on the original gas collector's ordinary hatches. */
public final class LargeGasCollectorMachine extends GTLAddWorkableElectricMultipleRecipesMachine {
    public static final int CROSS_RECIPE_THREADS = 20;
    // MultiBlockMachineA.LARGE_GAS_COLLECTOR uses accurateParallel(..., 100000, false).
    public static final int PARALLEL = 100_000;

    public LargeGasCollectorMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public int getMaxParallel() {
        return PARALLEL;
    }

    @Override
    public RecipeLogic createRecipeLogic(Object... args) {
        return ThreadLimitedRecipeLogic.perRecipe(this, CROSS_RECIPE_THREADS);
    }

    @Override
    public boolean keepSubscribing() {
        return true;
    }

    @Override
    protected IFancyConfigurator createConfigurators() {
        // Keep the controller's existing controls, without an extra batch-duration dial.
        return null;
    }
}
