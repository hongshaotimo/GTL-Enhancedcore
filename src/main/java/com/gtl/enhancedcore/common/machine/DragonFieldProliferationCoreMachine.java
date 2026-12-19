package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.gui.TitledMultiblockUIWidget;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import net.minecraft.world.entity.player.Player;

/** The normal pattern also needs the DF-3 shell when the shared lifecycle mixin is disabled. */
public final class DragonFieldProliferationCoreMachine extends WorkableElectricMultiblockMachine {
    public DragonFieldProliferationCoreMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (!MachineOverrideConfig.current().replaceOriginalStructures()) DraconicVolumes.of(getLevel()).track(this);
    }

    @Override public void onUnload() {
        if (!MachineOverrideConfig.current().replaceOriginalStructures()) DraconicVolumes.of(getLevel()).untrack(this);
        super.onUnload();
    }

    @Override
    public ModularUI createUI(Player player) {
        return TitledMultiblockUIWidget.create(this, player);
    }
}
