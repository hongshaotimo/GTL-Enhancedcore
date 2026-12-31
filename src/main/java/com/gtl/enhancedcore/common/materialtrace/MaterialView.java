package com.gtl.enhancedcore.common.materialtrace;

import appeng.api.stacks.AEKey;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.*;

public record MaterialView(int menu, long session, long sequence, long revision, long time, Data data) {
    public static final int PAGE = 12, LIMIT = 16384;
    private static final String PREFIX = "gtl_enhancedcore.material_trace.";
    private static final Component EMPTY = Component.empty();
    public enum Tab { HOLDINGS, FLOW, TRAIL, ALERTS, TARGET, PARALLEL, FAULTS, DETAIL, RANK, CHOOSE, SAVED, ORDER }
    public enum Op { OPEN, CLOSE, TAB, WINDOW, START, STOP, SAVE, ROW, BACK, SCOPE, PAGE, KEEP }
    public record Request(int menu, long session, long revision, long sequence, Op op, long value, int option,
                          long trace, long traceRevision, long ref, AEKey key) {}
    public record Row(Component text, String amount, Component detail, boolean link) {}
    public record Data(AEKey key, long generation, Tab tab, int window, boolean scoped, boolean switchable,
                       long stock, boolean virtual, Component headline, Component note, long low, int eta,
                       int offset, boolean next, boolean active, List<Row> rows) {}
    public static MutableComponent tr(String key, Object... args) {
        return Component.translatable(PREFIX + key, args);
    }

    // Most flow rows repeat the same interval. Leave arbitrary modded or styled components intact.
    private static void label(FriendlyByteBuf b, Component value, Component note) {
        if (value == note) b.writeByte(0);
        else if (value.equals(EMPTY)) b.writeByte(1);
        else if (value.getSiblings().isEmpty() && value.getStyle().isEmpty()
                && value.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                && t.getKey().startsWith(PREFIX) && t.getArgs().length == 0 && t.getFallback() == null) {
            b.writeByte(2);
            b.writeUtf(t.getKey().substring(PREFIX.length()), 80);
        } else {
            b.writeByte(3);
            b.writeComponent(value);
        }
    }
    private static Component label(FriendlyByteBuf b, Component note) {
        return switch (b.readUnsignedByte()) {
            case 0 -> note;
            case 1 -> Component.empty();
            case 2 -> tr(b.readUtf(80));
            case 3 -> b.readComponent();
            default -> throw new IllegalArgumentException("Invalid material row");
        };
    }
    private static String amount(FriendlyByteBuf b) {
        String n = b.readUtf(96);
        if (n.isEmpty()) return n;
        int start = n.charAt(0) == '-' ? 1 : 0;
        if (start == n.length()) throw new IllegalArgumentException("Missing digits");
        for (int i = start; i < n.length(); i++)
            if (n.charAt(i) < '0' || n.charAt(i) > '9') throw new IllegalArgumentException("Invalid digits");
        return n;
    }

    static void write(MaterialView view, FriendlyByteBuf b) {
        var d = view.data;
        b.writeVarInt(view.menu).writeLong(view.session).writeLong(view.sequence).writeLong(view.revision).writeLong(view.time);
        b.writeNbt(d.key == null ? null : d.key.toTagGeneric());
        b.writeLong(d.generation);
        b.writeEnum(d.tab);
        b.writeByte(d.window).writeBoolean(d.scoped).writeBoolean(d.switchable).writeLong(d.stock).writeBoolean(d.virtual);
        b.writeComponent(d.headline);
        b.writeComponent(d.note);
        b.writeLong(d.low).writeInt(d.eta).writeInt(d.offset).writeBoolean(d.next).writeBoolean(d.active);
        b.writeVarInt(d.rows.size());
        for (var row : d.rows) {
            label(b, row.text, d.note);
            b.writeUtf(row.amount, 96);
            label(b, row.detail, d.note);
            b.writeBoolean(row.link);
        }
    }
    static MaterialView read(FriendlyByteBuf b) {
        int menu = b.readVarInt();
        long session = b.readLong(), seq = b.readLong(), revision = b.readLong(), time = b.readLong();
        var tag = b.readNbt(new net.minecraft.nbt.NbtAccounter(32768));
        var key = tag == null ? null : AEKey.fromTagGeneric(tag);
        if (tag != null && (key == null || !key.toTagGeneric().equals(tag)))
            throw new IllegalArgumentException("Invalid material key");
        long generation = b.readLong();
        var tab = b.readEnum(Tab.class);
        int window = b.readUnsignedByte();
        boolean scoped = b.readBoolean(), switchable = b.readBoolean();
        long stock = b.readLong();
        boolean virtual = b.readBoolean();
        var title = b.readComponent();
        var note = b.readComponent();
        long low = b.readLong();
        int eta = b.readInt(), offset = b.readInt();
        boolean next = b.readBoolean(), active = b.readBoolean();
        int count = b.readVarInt();
        if (menu < 0 || session < 0 || seq < 0 || revision <= 0 || stock < -1 || low < -1 || eta < -1 || eta > 1440
                || key == null && (tab != Tab.CHOOSE || count != 0) || count < 0 || count > PAGE
                || offset < 0 || offset > 4096 || window != 1 && window != 10 && window != 60)
            throw new IllegalArgumentException("Invalid material page");
        var rows = new ArrayList<Row>(count);
        for (int i = 0; i < count; i++) rows.add(new Row(label(b, note), amount(b), label(b, note), b.readBoolean()));
        return new MaterialView(menu, session, seq, revision, time, new Data(key, generation, tab, window, scoped,
                switchable, stock, virtual, title, note, low, eta, offset, next, active, List.copyOf(rows)));
    }
}
