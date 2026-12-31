package com.gtl.enhancedcore.common.faulthistory;

import com.gregtechceu.gtceu.api.gui.fancy.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.lowdragmc.lowdraglib.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.*;

public final class FaultTab implements IFancyUIProvider {
    private final MetaMachine machine;
    private IGuiTexture icon;
    private int mark;
    public FaultTab(MetaMachine machine) { this.machine = machine; }
    public int mark() { return mark; }
    @Override public boolean hasPlayerInventory() { return false; }
    @Override public Component getTitle() {
        return FaultText.tr(mark == 2 ? "tab_active" : mark == 1 ? "tab_recent" : "tab");
    }
    @Override public IGuiTexture getTabIcon() {
        if (!machine.isRemote()) return IGuiTexture.EMPTY;
        if (icon == null) icon = clientIcon();
        return icon;
    }
    @OnlyIn(Dist.CLIENT) private IGuiTexture clientIcon() {
        return new com.gtl.enhancedcore.client.faulthistory.FaultIcon(this);
    }
    @Override public Widget createMainPage(FancyMachineUIWidget root) { return new FaultPanel(machine); }

    /** A single byte only when the mark changes. No list subscription on the home tab. */
    public Widget badge() {
        return new Widget(0, 0, 0, 0) {
            int next;
            @Override public void detectAndSendChanges() {
                if (gui == null || !(gui.entityPlayer instanceof ServerPlayer p) || p.server.getTickCount() < next) return;
                next = p.server.getTickCount() + 20;
                int value = 0;
                try {
                    var d = FaultRuntime.get(machine, false);
                    if (d != null && d.index != 0 && FaultScope.menu(p, machine)) {
                        if (d.root() != FaultLedger.Reason.UNKNOWN) value = 2;
                        else if (d.closed != null) for (var e : d.closed)
                            if (e.fault() && e.endedAt >= FaultRuntime.book.clock.now - FaultClock.HOUR) { value = 1; break; }
                    }
                } catch (RuntimeException unavailable) { FaultRuntime.failures++; }
                if (value != mark) { mark = value; writeUpdateInfo(94, b -> b.writeByte(mark)); }
            }
            @Override public void readUpdateInfo(int id, FriendlyByteBuf b) {
                if (id == 94 && b.isReadable()) mark = Math.min(2, b.readUnsignedByte());
                else super.readUpdateInfo(id, b);
            }
        };
    }
}
