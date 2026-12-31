package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.*;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.client.faulthistory.FaultView;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.*;

public final class FaultPanel extends WidgetGroup implements FaultQueue.Source {
    private static final int DATA = 95, REQUEST = 96;
    private final MetaMachine machine;
    private final FaultSession session = new FaultSession(false);
    private boolean queued;
    private Intent request;
    private int next, last = -10;
    public FaultPanel(MetaMachine m) {
        super(0, 0, 246, 184);
        machine = m;
    }
    private ServerPlayer viewer() {
        return gui != null && gui.entityPlayer instanceof ServerPlayer p && p.containerMenu instanceof ModularUIContainer ui
                && ui.getModularUI() == gui && gui.holder == machine && isVisible() && isActive() && getParent() != null ? p : null;
    }
    @Override public void detectAndSendChanges() {
        super.detectAndSendChanges();
        var p = viewer();
        if (p != null && !queued && p.server.getTickCount() >= next) queued = FaultQueue.offer(this);
    }
    @Override public void handleClientAction(int id, FriendlyByteBuf buf) {
        if (id != REQUEST) { super.handleClientAction(id, buf); return; }
        var p = viewer();
        if (p == null || request != null || p.server.getTickCount() == last || buf.readableBytes() != 30) return;
        var intent = Intent.read(buf);
        if (intent == null || intent.action() == null || intent.action().ordinal() < Action.LIST.ordinal()
                || intent.row() < 0 || intent.row() >= ROWS || !p.containerMenu.getCarried().isEmpty()) return;
        last = p.server.getTickCount();
        if (!queued) queued = FaultQueue.offer(this);
        if (queued) request = intent;
    }
    @Override public void sync(MinecraftServer server) {
        queued = false;
        var p = viewer();
        var intent = request;
        request = null;
        if (p == null || p.server != server) return;
        next = server.getTickCount() + 20;
        var frame = intent == null ? session.poll(p, machine)
                : session.request(p, machine, intent, () -> viewer() == p && FaultScope.menu(p, machine));
        if (frame != null) writeUpdateInfo(DATA, b -> b.writeNbt(frame));
    }

    @OnlyIn(Dist.CLIENT) private FaultView view;
    @OnlyIn(Dist.CLIENT) @Override public void readUpdateInfo(int id, FriendlyByteBuf b) {
        if (id != DATA) { super.readUpdateInfo(id, b); return; }
        if (b.readableBytes() <= 0 || b.readableBytes() > BYTES) return;
        if (view == null) view = new FaultView(false, intent -> writeClientAction(REQUEST, intent::write));
        view.accept(b.readNbt());
    }
    @OnlyIn(Dist.CLIENT) @Override public void drawInBackground(GuiGraphics g, int x, int y, float delta) {
        if (view == null || com.gtl.enhancedcore.client.materialtrace.MaterialClient.active()) return;
        var tip = view.draw(g, getPositionX(), getPositionY(), x, y);
        if (!tip.isEmpty() && gui != null && gui.getModularUIGui() != null)
            gui.getModularUIGui().setHoverTooltip(tip, ItemStack.EMPTY, null, null);
    }
    @OnlyIn(Dist.CLIENT) @Override public boolean mouseClicked(double x, double y, int button) {
        if (!isMouseOverElement(x, y)) return false;
        if (view != null && button == 0 && gui.entityPlayer.containerMenu.getCarried().isEmpty())
            view.click(x - getPositionX(), y - getPositionY());
        return true;
    }
    @OnlyIn(Dist.CLIENT) @Override public boolean mouseWheelMove(double x, double y, double delta) {
        if (!isMouseOverElement(x, y)) return false;
        if (view != null) view.scroll(delta);
        return true;
    }
    @OnlyIn(Dist.CLIENT) @Override public boolean keyPressed(int key, int scan, int mods) {
        return key == 256 && view != null && view.back() || super.keyPressed(key, scan, mods);
    }
}
