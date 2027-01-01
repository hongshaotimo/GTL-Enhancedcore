package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.utils.GTUtil;
import com.gtl.enhancedcore.common.gui.TitledMultiblockUIWidget;
import com.gtl.enhancedcore.common.recipe.PlusFactoryRecipeLogic;
import com.gtladd.gtladditions.api.machine.gui.MultiblockDisplayText;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/** MV 通用工厂 Plus 系列；每台机器只处理自己的配方类型。 */
public final class PlusFactoryMachine extends WorkableElectricMultiblockMachine {
    /** LV 基础并行。 */
    public static final int BASE_PARALLEL = 16;

    /** 并行上限。 */
    public static final int MAX_PARALLEL = 256;

    public static final double ENERGY_MULTIPLIER = 0.9;
    public static final double DURATION_MULTIPLIER = 0.6;

    private static final String MODE_FORMAT = "gtlEnhancedFactoryModes";
    private boolean legacyModesLoaded;

    @Override public void saveCustomPersistedData(net.minecraft.nbt.CompoundTag tag, boolean forDrop) {
        super.saveCustomPersistedData(tag, forDrop);
        if (!legacyModesLoaded) tag.putInt(MODE_FORMAT, 1);
    }

    @Override public void loadCustomPersistedData(net.minecraft.nbt.CompoundTag tag) {
        super.loadCustomPersistedData(tag);
        legacyModesLoaded = !tag.contains(MODE_FORMAT, net.minecraft.nbt.Tag.TAG_ANY_NUMERIC);
    }

    @Override public void onLoad() {
        super.onLoad();
        migrateLegacyMode();
    }

    /** fix1 moved ore washing out of Mixing Plus. Never silently interpret saved old index 3 as brewing. */
    public void migrateLegacyMode() {
        if (!legacyModesLoaded || getLevel() == null || isRemote()) return;
        legacyModesLoaded = false;
        if (getActiveRecipeType() != 3 || !"mixing_plus".equals(getDefinition().getId().getPath())) return;
        setActiveRecipeType(0);
        getRecipeLogic().setWorkingEnabled(false);
        var lock = (org.gtlcore.gtlcore.api.machine.trait.ILockRecipe) (Object) getRecipeLogic();
        if (lock.getLockRecipe() != null && lock.getLockRecipe().recipeType ==
                com.gregtechceu.gtceu.common.data.GTRecipeTypes.ORE_WASHER_RECIPES) {
            lock.setLock(false);
            lock.setLockRecipe(null);
        }
        getRecipeLogic().markLastRecipeDirty();
        markDirty();
    }

    public PlusFactoryMachine(IMachineBlockEntity holder, Object... args) {
        super(holder, args);
    }

    @Override
    protected RecipeLogic createRecipeLogic(Object... args) {
        return new PlusFactoryRecipeLogic(this);
    }

    @Override
    public boolean keepSubscribing() {
        return true;
    }

    /** LV 为 16 并行，每升一级翻倍，IV 及以上固定为 256。 */
    public int getMaxParallel() {
        if (com.gtl.enhancedcore.common.machine.galaxy.GalaxyLinks.unlimited(this)) return Integer.MAX_VALUE;
        int tier = Math.min(GTUtil.getFloorTierByVoltage(getMaxVoltage()), GTValues.IV);
        int base = BASE_PARALLEL;
        int cap = MAX_PARALLEL;
        long parallel = (long) base << Math.max(0, tier - GTValues.LV);
        return (int) Math.min(Math.min(Integer.MAX_VALUE, parallel), cap);
    }

    @Override
    public void addDisplayText(List<Component> text) {
        super.addDisplayText(text);
        if (isFormed()) MultiblockDisplayText.builder(text, true).addParallelsLine(getMaxParallel());
    }

    @Override
    public ModularUI createUI(Player player) {
        return TitledMultiblockUIWidget.create(this, player);
    }
}
