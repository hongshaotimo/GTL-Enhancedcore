package com.gtl.enhancedcore.common.ordertrace;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Text stays translated on the receiving client. A target reference is never a dimension or position. */
public record TraceView(int menu, long session, long revision, int selected, UUID order, AEKey product,
                        Map<Integer, Summary> cpus, List<Issue> issues, boolean partial, boolean graphRejection) {
    public static final UUID NONE = new UUID(0, 0);
    public static final int MAX_CPUS = 512, MAX_ISSUES = 64, MAX_LINES = 32;
    public static final int NORMAL = 0, RING = 1, CHECK = 2, BLOCKED = 3;
    public static final int CONTROL = 1, PATTERN = 2, TRAVEL = 4, PROVIDER = 8, TO_SOURCE = 16, BACK = 32;
    public static MutableComponent text(String id, Object... args) {
        return Component.translatable("gtl_enhancedcore.trace." + id, args);
    }
    public static Component level(int level) {
        return text(switch (level) { case RING -> "ring"; case CHECK -> "check"; case BLOCKED -> "blocked"; default -> "title"; });
    }
    static Component amount(AEKey key, Object n) {
        return key instanceof AEFluidKey ? text("fluid", n.toString()) : Component.literal(n.toString());
    }
    public record Summary(UUID order, AEKey product, int severity, int count, Component reason) {}
    public record Line(AEKey icon, Component text, Component detail, long ref, int actions, List<Line> step) {
        public Line(AEKey icon, Component text, Component detail, long ref, int actions) {
            this(icon, text, detail, ref, actions, List.of());
        }
        public Line(Component text) { this(null, text, null, 0, 0); }
        public Line(AEKey icon, Component text) { this(icon, text, null, 0, 0); }
    }
    public record Issue(long id, int severity, AEKey item, Component reason, Component tip,
                        long ref, int actions, List<Line> lines, List<AEKey> associated) {
        public boolean marked() { return severity > NORMAL; }
    }
    public int severity() { return issues.isEmpty() ? NORMAL : issues.getFirst().severity; }
    public int count() { return (int)issues.stream().filter(i -> i.severity >= CHECK).count(); }
    public Issue find(AEKey key) {
        for (var issue : issues) if (issue.marked() && (key.equals(issue.item) || issue.associated.contains(key))) return issue;
        return null;
    }

    private static int size(FriendlyByteBuf b, int limit) {
        int size = b.readVarInt();
        if (size < 0 || size > limit) throw new IllegalArgumentException("Invalid order trace count");
        return size;
    }
    // A delta is applicable only to its immediate predecessor on this exact menu and order.
    // Removal is explicit. Detail pages are replaced atomically so actions and text cannot diverge.
    static void write(TraceView view, TraceView previous, FriendlyByteBuf b) {
        b.writeVarInt(view.menu);
        b.writeLong(view.session);
        b.writeLong(view.revision);
        b.writeVarInt(view.selected);
        b.writeUUID(view.order);
        b.writeLong(previous == null ? 0 : previous.revision);
        AEKey.writeOptionalKey(b, view.product);
        b.writeBoolean(view.partial);
        b.writeBoolean(view.graphRejection);
        var updates = view.cpus;
        if (previous != null) {
            b.writeVarInt((int)previous.cpus.keySet().stream().filter(s -> !view.cpus.containsKey(s)).count());
            for (int serial : previous.cpus.keySet()) if (!view.cpus.containsKey(serial)) b.writeVarInt(serial);
            updates = new HashMap<>(view.cpus);
            updates.entrySet().removeIf(e -> e.getValue().equals(previous.cpus.get(e.getKey())));
        }
        b.writeVarInt(updates.size());
        updates.forEach((serial, summary) -> {
            b.writeVarInt(serial);
            b.writeUUID(summary.order);
            AEKey.writeOptionalKey(b, summary.product);
            b.writeByte(summary.severity);
            b.writeVarInt(summary.count);
            b.writeComponent(summary.reason);
        });
        boolean unchanged = previous != null && view.issues.equals(previous.issues);
        b.writeBoolean(unchanged);
        if (unchanged) return;
        b.writeVarInt(view.issues.size());
        for (var issue : view.issues) {
            b.writeLong(issue.id);
            b.writeByte(issue.severity);
            AEKey.writeOptionalKey(b, issue.item);
            b.writeComponent(issue.reason);
            b.writeComponent(issue.tip);
            b.writeLong(issue.ref);
            b.writeByte(issue.actions);
            b.writeVarInt(issue.associated.size());
            for (var key : issue.associated) AEKey.writeOptionalKey(b, key);
            b.writeVarInt(issue.lines.size());
            for (var line : issue.lines) {
                writeLine(b, line);
                b.writeVarInt(line.step.size());
                for (var child : line.step) writeLine(b, child);
            }
        }
    }
    private static void writeLine(FriendlyByteBuf b, Line line) {
        AEKey.writeOptionalKey(b, line.icon);
        b.writeComponent(line.text);
        b.writeNullable(line.detail, FriendlyByteBuf::writeComponent);
        b.writeLong(line.ref);
        b.writeByte(line.actions);
    }
    private static Line readLine(FriendlyByteBuf b) {
        return new Line(AEKey.readOptionalKey(b), b.readComponent(), b.readNullable(FriendlyByteBuf::readComponent),
                b.readLong(), b.readUnsignedByte());
    }
    static TraceView read(FriendlyByteBuf b, TraceView previous) {
        int menu = b.readVarInt();
        long session = b.readLong(), revision = b.readLong();
        int selected = b.readVarInt();
        UUID order = b.readUUID();
        long base = b.readLong();
        if (base != 0 && (previous == null || previous.menu != menu || previous.selected != selected
                || previous.session != session || previous.revision != base || !previous.order.equals(order)
                || revision <= base)) return null;
        var product = AEKey.readOptionalKey(b);
        boolean partial = b.readBoolean();
        boolean graphRejection = b.readBoolean();
        var cpus = new HashMap<Integer, Summary>();
        if (base != 0) {
            cpus.putAll(previous.cpus);
            for (int i = size(b, MAX_CPUS); i > 0; --i) cpus.remove(b.readVarInt());
        }
        for (int i = size(b, MAX_CPUS); i > 0; i--)
            cpus.put(b.readVarInt(), new Summary(b.readUUID(), AEKey.readOptionalKey(b), b.readUnsignedByte(), b.readVarInt(), b.readComponent()));
        if (cpus.size() > MAX_CPUS) return null;
        if (b.readBoolean()) return base == 0 ? null : new TraceView(menu, session, revision, selected,
                order, product, Map.copyOf(cpus), previous.issues, partial, graphRejection);
        var issues = new ArrayList<Issue>();
        for (int i = size(b, MAX_ISSUES); i > 0; i--) {
            long id = b.readLong();
            int severity = b.readUnsignedByte();
            AEKey item = AEKey.readOptionalKey(b);
            Component reason = b.readComponent(), tip = b.readComponent();
            long ref = b.readLong();
            int actions = b.readUnsignedByte();
            var associated = new ArrayList<AEKey>();
            for (int j = size(b, MAX_LINES); j > 0; j--) associated.add(AEKey.readOptionalKey(b));
            var lines = new ArrayList<Line>();
            for (int j = size(b, MAX_LINES); j > 0; j--) {
                var line = readLine(b);
                int extra = size(b, MAX_LINES);
                if (extra == 0) lines.add(line);
                else {
                    var step = new ArrayList<Line>(extra);
                    for (int k = 0; k < extra; k++) step.add(readLine(b));
                    lines.add(new Line(line.icon, line.text, line.detail, line.ref, line.actions, List.copyOf(step)));
                }
            }
            issues.add(new Issue(id, severity, item, reason, tip, ref, actions, List.copyOf(lines), List.copyOf(associated)));
        }
        return new TraceView(menu, session, revision, selected, order, product, Map.copyOf(cpus), List.copyOf(issues), partial, graphRejection);
    }
}
