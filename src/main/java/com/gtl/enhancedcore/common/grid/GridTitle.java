package com.gtl.enhancedcore.common.grid;

import com.gregtechceu.gtceu.api.gui.fancy.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import net.minecraft.network.FriendlyByteBuf;

/** Menu-local title sync. Definition.getDescriptionId and automation names never change. */
public final class GridTitle extends Widget {
    private final TitleBarWidget title;
    private IFancyUIProvider provider;
    private boolean back, pages;
    private String value;

    public GridTitle(TitleBarWidget title) { super(0, 0, 0, 0); this.title = title; }
    public void track(IFancyUIProvider provider, boolean back, boolean pages) {
        this.provider = provider;
        this.back = back;
        this.pages = pages;
    }
    @Override public void detectAndSendChanges() {
        if (provider instanceof MetaMachine machine && machine instanceof GridProfile.Host) {
            String current = GridInsights.customName(machine);
            if (!current.equals(value)) {
                value = current;
                writeUpdateInfo(21, b -> b.writeUtf(current, 64));
            }
        }
    }
    @Override public void readUpdateInfo(int id, FriendlyByteBuf buffer) {
        if (id != 21) return;
        String current = buffer.readUtf(64);
        if (provider instanceof GridProfile.Host host) {
            host.enhanced$grid().name = current;
            title.updateState(provider, back, pages);
        }
    }
}
