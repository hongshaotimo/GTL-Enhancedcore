package com.gtl.enhancedcore.common.machine;

import com.gtl.enhancedcore.common.machine.hatch.ThreadHatches;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.gui.TitledMultiblockUIWidget;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic;
import com.gtladd.gtladditions.api.machine.multiblock.GTLAddWorkableElectricParallelHatchMultipleRecipesMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import net.minecraft.world.entity.player.Player;

/** UHV fragment collector using ADD cross-recipe batching and the upstream collection rates. */
public final class StarCoreStripperMachine extends GTLAddWorkableElectricParallelHatchMultipleRecipesMachine {
    /** 跨配方线程。 */
    public static final int CROSS_RECIPE_THREADS = 128;
    /** 能耗倍率。 */
    public static final double ENERGY_MULTIPLIER = 256.0;
    /** 时长倍率。 */
    public static final double DURATION_MULTIPLIER = 0.25;

    public StarCoreStripperMachine(IMachineBlockEntity holder, Object... args) {
        super(holder, args);
    }

    // The shared volume lifecycle mixin is disabled with foreign structure replacements.
    // SC-2 owns its model and collision even when loading the normal pattern.
    @Override public void onLoad() {
        super.onLoad();
        if (!MachineOverrideConfig.current().replaceOriginalStructures()) DraconicVolumes.of(getLevel()).track(this);
    }

    @Override public void onUnload() {
        if (!MachineOverrideConfig.current().replaceOriginalStructures()) DraconicVolumes.of(getLevel()).untrack(this);
        super.onUnload();
    }

    @Override public RecipeLogic createRecipeLogic(Object... args) {
        var logic = new FixedThreadRecipeLogic(this);
        logic.setReduction(ENERGY_MULTIPLIER,
                DURATION_MULTIPLIER);
        return logic;
    }

    private static final class FixedThreadRecipeLogic extends GTLAddMultipleRecipesLogic {
        private FixedThreadRecipeLogic(GTLAddWorkableElectricParallelHatchMultipleRecipesMachine machine) {
            super(machine);
        }

        @Override public int getMultipleThreads() {
            return ThreadHatches.add(getMachine(), CROSS_RECIPE_THREADS);
        }
    }

    @Override
    public ModularUI createUI(Player player) {
        return TitledMultiblockUIWidget.create(this, player);
    }
}
