package com.gtl.enhancedcore.common.grid;

import com.gregtechceu.gtceu.api.gui.fancy.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.hepdd.gtmthings.common.block.machine.electric.WirelessEnergyMonitor;
import com.lowdragmc.lowdraglib.gui.texture.*;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

public record GridTab(MetaMachine machine, String mode) implements IFancyUIProvider {
    public static void attach(TabsWidget tabs, IFancyUIProvider provider) {
        if (!(provider instanceof MetaMachine machine)) return;
        String mode;
        if (machine instanceof GridProfile.Host) mode = "settings";
        else if (machine instanceof WirelessEnergyMonitor) mode = "top";
        else if (machine.getClass().getName().equals("com.xingmot.gtmadvancedhatch.common.machines.adaptivehatch.AdaptiveNetEnergyTerminal"))
            mode = "ports";
        else return;
        tabs.attachSubTab(new GridTab(machine, mode));
    }

    @Override public Widget createMainPage(FancyMachineUIWidget root) { return new GridPanel(this); }
    @Override public boolean hasPlayerInventory() { return false; }
    @Override public IGuiTexture getTabIcon() {
        return new ItemStackTexture((switch (mode) {
            case "ports" -> Items.COMPASS;
            case "top" -> Items.CLOCK;
            default -> Items.NAME_TAG;
        }).getDefaultInstance());
    }
    @Override public Component getTitle() { return Component.translatable("gtl_enhancedcore.grid." + mode); }
}
