package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gtl.enhancedcore.common.gui.TitledMultiblockUIWidget;
import com.gtl.enhancedcore.common.machine.hatch.NeutronArrayHatchMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;
import net.minecraft.world.entity.player.Player;

public final class NeutronControlFactoryMachine extends WorkableElectricMultiblockMachine {
    public static final int BASE_PARALLEL = 4096;

    public NeutronControlFactoryMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    public int parallelLimit() {
        if (isFormed()) {
            for (var part : getParts()) {
                if (part instanceof NeutronArrayHatchMachine hatch) return BASE_PARALLEL + hatch.parallelBonus();
            }
        }
        return BASE_PARALLEL;
    }

    public static Component parallelInfo(int limit) {
        return Component.translatable("gui.gtl_enhancedcore.neutron_array.limit", limit).withStyle(ChatFormatting.AQUA);
    }

    @Override
    public void addDisplayText(List<Component> text) {
        super.addDisplayText(text);
        if (isFormed()) text.add(parallelInfo(parallelLimit()));
    }

    @Override
    public ModularUI createUI(Player player) {
        return TitledMultiblockUIWidget.create(this, player);
    }
}
