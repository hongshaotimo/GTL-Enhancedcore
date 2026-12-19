package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ArcanicAstrograph;
import com.gtladd.gtladditions.common.recipe.GTLAddRecipesTypes;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

/** Server-owned AA-1 drive. RecipeLogic.lastRecipe is not synchronized to a remote client. */
public final class AstrographClock extends MachineTrait {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(AstrographClock.class);
    private static final long OFF = Long.MIN_VALUE, RUN = Long.MAX_VALUE;
    @DescSynced private volatile long runningUntil = OFF;
    @DescSynced private volatile long compressUntil = OFF;
    @DescSynced private volatile long arrays;
    private long sentDrive = OFF, sentCompression = OFF, sentArrays;

    public interface Access { AstrographClock enhanced$astrographClock(); }
    public AstrographClock(MetaMachine machine) { super(machine); }
    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }

    public long arrays() { return arrays; }
    public boolean driving(long time) { return runningUntil >= time; }
    public boolean compressing(long time) { return compressUntil >= time; }

    // Capture successful sub-tick completions before the upstream implementation clears its recipe.
    public void finish() {
        var chart = (ArcanicAstrograph) machine;
        if (chart.getLevel() == null || chart.getLevel().isClientSide || !chart.isFormed()) return;
        var recipe = chart.getRecipeLogic().getLastRecipe();
        if (recipe == null) return;
        long time = chart.getLevel().getGameTime();
        runningUntil = time + 12;
        if (recipe.recipeType == GTLAddRecipesTypes.COMPRESSED_ASTRAL_ARRAY) compressUntil = time + 12;
    }

    private static long phase(long old, long tick, boolean active) {
        if (active) return RUN;
        if (old == RUN) return tick + 11;
        return old >= tick ? old : OFF;
    }

    public void sample(long time) {
        var chart = (ArcanicAstrograph) machine;
        if (!chart.isFormed() || chart.getHolder().self().isRemoved()) {
            arrays = 0;
            runningUntil = compressUntil = OFF;
        } else {
            var logic = chart.getRecipeLogic();
            boolean squeeze = logic.isWorkingEnabled() && chart.isRunningAstralCompression();
            runningUntil = phase(runningUntil, time, squeeze || logic.isWorkingEnabled() && logic.isWorking());
            compressUntil = phase(compressUntil, time, squeeze);
            arrays = Math.max(0, chart.getAstralArrayCount());
        }
        // LDLib reads traits asynchronously. Explicitly flag edge changes and expiry,
        // never send the continuously advancing world clock.
        if (runningUntil != sentDrive || compressUntil != sentCompression || arrays != sentArrays) {
            sentDrive = runningUntil;
            sentCompression = compressUntil;
            sentArrays = arrays;
            getSyncStorage().markAllDirty();
        }
    }
}
