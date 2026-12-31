package com.gtl.enhancedcore.common.grid;

import com.gtl.enhancedcore.client.grid.GridView;
import com.lowdragmc.lowdraglib.gui.widget.TextFieldWidget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

/** All actions travel through the original modular container. The page owns the preview and its one-shot nonce. */
public final class GridPanel extends WidgetGroup {
    public static final int REFRESH = 61, NAME = 62, RESERVE = 63, PREVIEW = 64, CONFIRM = 65;
    public final GridTab tab;
    public final boolean ae;
    public String committedName = "";
    public final String[] draft = {"", "", ""};
    private final TextFieldWidget[] fields = new TextFieldWidget[3];
    private AdaptiveSession ports;
    private long nonce, revision;
    private int last = -100, heartbeat;
    private UUID team;
    private boolean ready;
    private GridView view;
    private CompoundTag incoming;

    public GridPanel(GridTab tab) {
        super(0, 0, 254, 188);
        this.tab = tab;
        this.ae = tab.machine() instanceof com.gtl.enhancedcore.common.machine.ore.OreCenterMachine;
        switch (tab.mode()) {
            case "ports" -> {
                field(0, 5, 43, 158, 72);
                field(1, 5, 164, 128, 20);
            }
            case "settings" -> {
                field(0, 5, 18, 156, 64);
                field(1, 5, 84, 119, 256);
                field(2, 130, 84, 119, 256);
            }
        }
    }
    private void field(int index, int x, int y, int width, int max) {
        var editor = new TextFieldWidget(x, y, width, 15, () -> draft[index], s -> draft[index] = s)
                .setMaxStringLength(max);
        editor.setClientSideWidget();
        fields[index] = editor;
        addWidget(editor);
    }
    public void set(int index, String value) {
        draft[index] = value;
        fields[index].setCurrentString(value);
    }
    public void showFields(boolean show) {
        for (var field : fields) if (field != null) {
            field.setVisible(show);
            field.setActive(show);
        }
    }
    private void send(CompoundTag data, boolean live) {
        if (!live) nonce = RandomSource.create().nextLong();
        data.putLong("nonce", nonce);
        data.putBoolean("live", live);
        var list = data.getList("rows", Tag.TAG_COMPOUND);
        data.remove("rows");
        for (int i = 0; i < Math.max(1, list.size()); i += 40) {
            var slice = new ListTag();
            for (int j = i; j < Math.min(i + 40, list.size()); j++) slice.add(list.get(j));
            var packet = data.copy();
            packet.put("rows", slice);
            packet.putBoolean("first", i == 0);
            packet.putBoolean("last", i + 40 >= list.size());
            writeUpdateInfo(60, b -> b.writeNbt(packet));
        }
    }
    private void refresh(ServerPlayer player, String message) {
        CompoundTag data;
        team = GridFlow.account(player.getUUID());
        if (tab.mode().equals("settings")) {
            data = GridStatus.settings(tab.machine(), player);
            revision = data.getLong("revision");
        } else if (!GridFlow.installed) {
            data = new CompoundTag();
            message = "unsupported";
        } else if (tab.mode().equals("top")) data = GridStatus.top(player);
        else {
            ports = new AdaptiveSession(tab.machine());
            data = ports.refresh(player);
        }
        if (!message.isBlank()) data.putString("message", message);
        send(data, false);
    }
    @Override public void detectAndSendChanges() {
        super.detectAndSendChanges();
        if (gui == null || !(gui.entityPlayer instanceof ServerPlayer player)) return;
        if (!ready || ++heartbeat % 20 == 0) {
            if (!GridAccess.session(player, tab.machine())) {
                if (ready) player.closeContainer();
                return;
            }
            if (!ready || !Objects.equals(team, GridFlow.account(player.getUUID()))) {
                ready = true;
                refresh(player, "");
            } else if (tab.mode().equals("settings")) {
                var tag = GridStatus.settings(tab.machine(), player);
                if (revision != tag.getLong("revision")) refresh(player, "stale");
                else send(tag, true);
            } else if (ports != null && !ports.open(player)) refresh(player, "stale");
        }
    }
    @Override public void handleClientAction(int id, FriendlyByteBuf buf) {
        if (id < REFRESH || id > CONFIRM) { super.handleClientAction(id, buf); return; }
        if (!ready || gui == null || !(gui.entityPlayer instanceof ServerPlayer player)
                || !GridAccess.session(player, tab.machine()) || nonce != buf.readLong()) return;
        if (!Objects.equals(team, GridFlow.account(player.getUUID()))) { refresh(player, "stale"); return; }
        int now = GridFlow.tick();
        if (id == REFRESH) {
            if (now - last >= 5) { last = now; refresh(player, ""); }
            return;
        }
        if (tab.mode().equals("settings") && (id == NAME || id == RESERVE)) {
            String outcome = id == NAME ? GridStatus.save(tab.machine(), revision, buf.readUtf(64), false, "", "")
                    : GridStatus.save(tab.machine(), revision, null, buf.readBoolean(), buf.readUtf(256), buf.readUtf(256));
            refresh(player, outcome);
        } else if (ports != null && id == PREVIEW) {
            send(ports.preview(player, buf.readLong(), buf.readVarIntArray(128)), false);
        } else if (ports != null && id == CONFIRM) {
            send(ports.commit(player), false);
        }
    }
    @Override public void readUpdateInfo(int id, FriendlyByteBuf buffer) {
        if (id != 60) { super.readUpdateInfo(id, buffer); return; }
        var packet = buffer.readNbt();
        if (packet == null) return;
        if (packet.getBoolean("first")) incoming = packet;
        else if (incoming != null) incoming.getList("rows", Tag.TAG_COMPOUND).addAll(packet.getList("rows", Tag.TAG_COMPOUND));
        if (incoming != null && packet.getBoolean("last")) {
            nonce = incoming.getLong("nonce");
            if (tab.mode().equals("settings")) committedName = incoming.getString("name");
            client().accept(incoming);
            incoming = null;
        }
    }
    private GridView client() {
        if (view == null) view = new GridView(this);
        return view;
    }
    public void action(int id, java.util.function.Consumer<FriendlyByteBuf> payload) {
        writeClientAction(id, b -> { b.writeLong(nonce); payload.accept(b); });
    }
    @Override public void drawInBackground(GuiGraphics g, int mx, int my, float ticks) {
        client().draw(g, mx, my);
        super.drawInBackground(g, mx, my, ticks);
        if (tab.mode().equals("ports")) for (int i = 0; i < 2; i++) {
            var field = fields[i];
            if (field.isVisible() && draft[i].isEmpty())
                client().prompt(g, i, field.getPositionX() + (field.isFocus() ? 11 : 5), field.getPositionY() + 4, field.getSizeWidth() - 16);
        }
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (view != null && view.click(x, y, button)) return true;
        return super.mouseClicked(x, y, button);
    }
    @Override public boolean mouseWheelMove(double x, double y, double delta) {
        if (view != null && isMouseOverElement(x, y) && view.scroll(delta)) return true;
        return super.mouseWheelMove(x, y, delta);
    }
}
