package com.gtl.enhancedcore.common.parallelcheck;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.client.parallelcheck.ParallelView;
import com.gtl.enhancedcore.common.ordertrace.ParallelTrace;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import io.netty.buffer.Unpooled;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.*;

/** Read-only subpage in the existing GT menu. Requests have no positional, network or quantity arguments. */
public final class ParallelPanel extends WidgetGroup {
    public static final int WIDTH = 244, HEIGHT = 176, ROWS = 6, LIMIT = 15_872;
    public static final int BATCH = 1, THREADS = 2, RECENT = 3, DETAIL = 4, HISTORY = 5;
    public static final int BACK = 6, PREV = 7, NEXT = 8, LOWER = 9, HIGHER = 10, DEFAULT = 11,
            ORDER = 12, PATTERN = 13, FAULT = 14, MATERIAL = 15, LAST = 16, LIVE = 17, PICK = 32;
    public static final int TEXT = 0, TITLE = 1, LINK = 2, TIP = 3, JOB = 4, SELECTED = 5, NOTE = 6, ADMISSION = 7;
    private static final int DATA = 87, REQUEST = 88;
    private static final int TARGET = (1 << LOWER) | (1 << HIGHER) | (1 << DEFAULT);
    private static final int BUTTONS = TARGET | (1 << ORDER) | (1 << PATTERN) | (1 << MATERIAL) | (1 << FAULT) | (1 << LIVE);
    public record Row(int role, Component text, Component right, Component tooltip, int action, ResourceLocation icon) {}
    public record Frame(int mode, int page, boolean more, int buttons, Component status, List<Row> rows) {
        public boolean accepts(int action) {
            if (action == BATCH || action == THREADS || action == RECENT) return true;
            if (action == PREV) return page > 0;
            if (action == NEXT) return more;
            if (action == BACK) return mode != BATCH || page > 0;
            if (action > 0 && action < PICK && (buttons & 1 << action) != 0) return true;
            if (action > 0) for (var row : rows) if (row.action == action) return true;
            return false;
        }
    }
    private final MetaMachine machine;
    private final ParallelSheets sheets = new ParallelSheets();
    private long session;
    private int revision, sequence, nextRefresh, lastAction, pending;
    private Frame frame;
    private int desiredTab;
    private long requestedAt;
    boolean queued;

    public ParallelPanel(MetaMachine machine) {
        super(0, 0, WIDTH, HEIGHT);
        this.machine = machine;
    }
    private ServerPlayer player() {
        if (gui == null || !(gui.entityPlayer instanceof ServerPlayer p) || !(p.containerMenu instanceof ModularUIContainer c)
                || c.getModularUI() != gui || gui.holder != machine || p.isRemoved() || !p.isAlive() || p.isSpectator()
                || !isActive() || !isVisible() || getParent() == null) return null;
        return p;
    }
    @Override public void detectAndSendChanges() {
        super.detectAndSendChanges();
        var p = player();
        if (p != null && p.server.getTickCount() >= nextRefresh) ParallelQueries.enqueue(this);
    }
    @Override public void handleClientAction(int id, FriendlyByteBuf in) {
        if (id != REQUEST) { super.handleClientAction(id, in); return; }
        var p = player();
        if (p == null || session == 0 || in.readableBytes() != 17 || in.readLong() != session || in.readInt() != revision) return;
        int seq = in.readInt(), action = in.readUnsignedByte();
        if (seq <= sequence || seq - sequence > 128 || seq <= 0 || pending != 0 || frame == null
                || !frame.accepts(action) || !p.containerMenu.getCarried().isEmpty()) return;
        int now = p.server.getTickCount();
        if (lastAction > 0 && now - lastAction < (action >= ORDER && action <= MATERIAL ? 4 : 1)) return;
        sequence = seq; lastAction = now; pending = action;
        ParallelQueries.enqueue(this);
    }
    void refresh() {
        var p = player();
        int action = pending;
        pending = 0;
        if (p == null) return;
        nextRefresh = p.server.getTickCount() + 15;
        if (session == 0) session = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        try {
            if (!ParallelTrace.allowed(p, machine) || !ParallelTrace.localOrLease(p, machine)) {
                update(ParallelSheets.unavailable("denied"));
                return;
            }
            var data = sheets.make(p, machine, session, revision, action);
            if (player() == p) update(data);
        } catch (RuntimeException ex) {
            ParallelSignals.errors++;
            if (player() == p) update(ParallelSheets.unavailable("unavailable"));
        }
    }
    private void update(Frame data) {
        if (data.equals(frame) && !sheets.changedTarget) return;
        var out = new FriendlyByteBuf(Unpooled.buffer(512, 65_536));
        try {
            out.writeLong(session).writeInt(++revision);
            writeFrame(out, data);
            if (out.writerIndex() > LIMIT) {
                out.writerIndex(12);
                data = ParallelSheets.unavailable("partial");
                writeFrame(out, data);
            }
            var payload = new byte[out.writerIndex()];
            out.readBytes(payload);
            writeUpdateInfo(DATA, b -> b.writeBytes(payload));
            frame = data;
        } finally { out.release(); }
    }
    static void writeFrame(FriendlyByteBuf out, Frame data) {
        out.writeByte(data.mode).writeShort(data.page).writeBoolean(data.more).writeInt(data.buttons);
        ParallelComponents.write(out, data.status);
        out.writeByte(data.rows.size());
        for (var r : data.rows) {
            out.writeByte(r.role).writeByte(r.action);
            ParallelComponents.write(out, r.text);
            ParallelComponents.write(out, r.right);
            ParallelComponents.write(out, r.tooltip);
            if (r.icon == null || r.icon.toString().length() > 184) out.writeByte(0);
            else out.writeUtf(r.icon.toString(), 184);
        }
    }
    static Frame readFrame(FriendlyByteBuf in) {
        int mode = in.readUnsignedByte(), page = in.readUnsignedShort();
        if (mode < BATCH || mode > HISTORY || page > ParallelDirectory.MAX_PAGE) return null;
        boolean more = in.readBoolean();
        int buttons = in.readInt();
        var status = ParallelComponents.read(in);
        int size = in.readUnsignedByte();
        if (size > ROWS || (buttons & ~BUTTONS) != 0 || (buttons & TARGET) != 0
                && ((buttons & TARGET) != TARGET || mode != DETAIL || status == null)) return null;
        var result = new ArrayList<Row>(size);
        for (int i = 0; i < size; i++) {
            int role = in.readUnsignedByte(), act = in.readUnsignedByte();
            if (role > ADMISSION || role == ADMISSION && (mode != THREADS || act < PICK) || act != 0 && act != THREADS && act != RECENT && act != DETAIL && act != LAST
                    && act != MATERIAL && (act < PICK || act >= PICK + ROWS)) return null;
            var value = ParallelComponents.read(in);
            var right = ParallelComponents.read(in);
            var hint = ParallelComponents.read(in);
            var icon = in.readUtf(184);
            var resource = icon.isEmpty() ? null : ResourceLocation.tryParse(icon);
            if (value == null || (role == ADMISSION || !icon.isEmpty()) && resource == null) return null;
            result.add(new Row(role, value, right, hint, act, resource));
        }
        return in.isReadable() ? null : new Frame(mode, page, more, buttons, status, List.copyOf(result));
    }
    @Override public void readUpdateInfo(int id, FriendlyByteBuf in) {
        if (id != DATA) { super.readUpdateInfo(id, in); return; }
        if (in.readableBytes() < 23 || in.readableBytes() > LIMIT) return;
        try {
            long token = in.readLong();
            int rev = in.readInt();
            if (token <= 0 || session != 0 && token != session || rev <= revision) return;
            var next = readFrame(in);
            if (next == null) return;
            var prior = frame;
            session = token; revision = rev; frame = next;
            int tab = desiredTab;
            desiredTab = 0;
            // A periodic update may overtake the click. Only a fixed, read-only tab can be
            // requested once more, with the new revision, while the same page is still open.
            if (tab != 0 && prior != null && next.mode != tab && next.mode == prior.mode
                    && next.page == prior.page && System.nanoTime() - requestedAt < 1_500_000_000L
                    && gui != null && gui.entityPlayer.containerMenu instanceof ModularUIContainer c
                    && c.getModularUI() == gui && c.getCarried().isEmpty()
                    && isVisible() && isActive() && getParent() != null) sendRequest(tab);
        } catch (RuntimeException ignored) { /* malformed or obsolete update */ }
    }
    public Frame frame() { return frame; }
    public void request(int action) {
        desiredTab = 0;
        if (frame == null || !frame.accepts(action)) return;
        if (action >= BATCH && action <= RECENT && action != frame.mode) {
            desiredTab = action;
            requestedAt = System.nanoTime();
        }
        sendRequest(action);
    }
    private void sendRequest(int action) {
        if (sequence >= Integer.MAX_VALUE - 1) return;
        int next = ++sequence, expected = revision;
        writeClientAction(REQUEST, b -> b.writeLong(session).writeInt(expected).writeInt(next).writeByte(action));
    }
    @OnlyIn(Dist.CLIENT) private ParallelView view;
    @OnlyIn(Dist.CLIENT) @Override public void drawInBackground(GuiGraphics g, int mx, int my, float ticks) {
        if (view == null) view = new ParallelView(this);
        view.draw(g, mx, my);
    }
    @OnlyIn(Dist.CLIENT) @Override public boolean mouseClicked(double x, double y, int button) {
        if (!isMouseOverElement(x, y)) return false;
        if (view != null && button == 0 && gui.entityPlayer.containerMenu.getCarried().isEmpty()) view.click(x, y);
        return true;
    }
    @OnlyIn(Dist.CLIENT) @Override public boolean mouseWheelMove(double x, double y, double delta) {
        if (!isMouseOverElement(x, y)) return false;
        if (delta != 0) request(delta < 0 ? NEXT : PREV);
        return true;
    }
}
