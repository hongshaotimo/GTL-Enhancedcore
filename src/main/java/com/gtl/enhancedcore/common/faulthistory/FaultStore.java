package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultLedger.*;
import com.gtl.enhancedcore.common.faulthistory.FaultLedger.Device;

import java.io.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.level.saveddata.SavedData;

/** Save once through the overworld's normal save cycle. Corruption is isolated per device. */
final class FaultStore extends SavedData {
    static final String ID = "gtl_enhancedcore_fault_history";
    static final int FORMAT = 3, MAX_BYTES = 8 << 20, MAX_DEVICE_BYTES = 256 << 10;
    final FaultLedger ledger;
    private CompoundTag unsupported;
    FaultStore() { this(new FaultClock()); }
    private FaultStore(FaultClock time) { ledger = new FaultLedger(time); }

    static FaultStore load(CompoundTag tag) {
        int schema = tag.getInt("schema");
        if (schema < 1 || schema > FORMAT) {
            // No predecessor in 7.8.17. Do not turn a newer file into an empty older one.
            var held = new FaultStore();
            held.unsupported = tag;
            held.ledger.drop();
            return held;
        }
        FaultStore store;
        try {
            store = new FaultStore(FaultClock.read(tag.getByteArray("clock")));
        } catch (IOException | RuntimeException invalid) {
            store = new FaultStore();
            store.ledger.drop();
            return store;
        }
        var rows = tag.getList("machines", Tag.TAG_BYTE_ARRAY);
        var book = store.ledger;
        book.dropped = Math.clamp(tag.getLong("dropped"), 0L, Long.MAX_VALUE / 2);
        book.lastDrop = tag.contains("lastDrop") ? Math.clamp(tag.getLong("lastDrop"), 0L, book.clock.now) : book.clock.now;
        if (rows.size() > MAX_DEVICES) book.drop();
        book.next = Math.clamp(tag.getLong("sequence"), 0L, Long.MAX_VALUE / 2);
        int bytes = 0;
        for (int i = 0; i < Math.min(rows.size(), MAX_DEVICES); i++) {
            var raw = ((ByteArrayTag)rows.get(i)).getAsByteArray();
            if (raw.length > MAX_DEVICE_BYTES || (bytes += raw.length) > MAX_BYTES) { book.drop(); continue; }
            try (var input = new DataInputStream(new ByteArrayInputStream(raw))) {
                store.readDevice(input, schema);
            } catch (IOException | RuntimeException malformed) { book.drop(); }
        }
        return store;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        if (unsupported != null) return unsupported;
        var book = ledger;
        var clock = book.clock;
        tag.putInt("schema", FORMAT);
        tag.putLong("sequence", book.next);
        long lost = book.dropped;
        var rows = new ListTag();
        try {
            byte[] times = clock.save();
            tag.putByteArray("clock", times);
            int size = times.length + 256;
            var bytes = new ByteArrayOutputStream(1024);
            var out = new DataOutputStream(bytes);
            // Newest devices with failures first. Idle spans use the remainder.
            for (int pass = 0; pass < 2; pass++) {
                for (var d : book.devices.reversed().values()) {
                    if ((d.index != 0) != (pass == 0)) continue;
                    if (size >= MAX_BYTES - 64) { lost++; continue; }
                    try {
                        bytes.reset();
                        if (!writeDevice(d, out)) continue;
                        if (bytes.size() > MAX_DEVICE_BYTES || size + bytes.size() + 8 > MAX_BYTES) {
                            lost++;
                            continue;
                        }
                        rows.add(new ByteArrayTag(bytes.toByteArray()));
                        size += bytes.size() + 8;
                    } catch (RuntimeException invalid) { lost++; }
                }
            }
        } catch (IOException invalid) { lost++; }
        tag.putLong("dropped", lost);
        tag.putLong("lastDrop", lost > book.dropped ? clock.now : book.lastDrop);
        tag.put("machines", rows);
        return tag;
    }

    private boolean writeDevice(Device d, DataOutputStream out) throws IOException {
        var c = ledger.clock;
        d.resolveIdle();
        long from = c.now - FaultClock.HOUR;
        if (d.mode == Mode.UNKNOWN && d.touched < from) return false;
        uuid(out, d.site.id());
        out.writeUTF(d.site.dimension());
        out.writeLong(d.site.pos());
        out.writeUTF(d.site.type());
        out.writeInt(d.lost);
        if (d.spans != null) for (var s : d.spans) {
            if (c.wall(s.end()) > from) span(out, s.start(), s.end(), s.mode(), s.reason(), s.continued());
        }
        if (d.mode != Mode.UNKNOWN && d.changed < d.until()) span(out, d.changed, d.until(), d.mode, d.cause, d.continued);
        out.writeLong(-1);
        var events = d.events(from, c.now, false);
        out.writeInt(events.size());
        for (var e : events) {
            out.writeLong(e.id);
            uuid(out, e.task);
            out.writeUTF(e.phase.name());
            out.writeUTF(e.reason.name());
            out.writeLong(e.start);
            out.writeLong(e.at);
            out.writeLong(e.lastAt);
            out.writeLong(e.open() ? c.now : e.endedAt);
            out.writeLong(e.elapsed(c));
            out.writeLong(e.ticks(c));
            out.writeLong(e.attempts);
            // A loaded snapshot is never evidence of uninterrupted work or recovery.
            out.writeUTF((e.open() ? End.INTERRUPTED : e.outcome).name());
            var s = e.scene;
            out.writeUTF(s.name());
            out.writeUTF(s.recipe());
            out.writeUTF(s.recipeType());
            out.writeUTF(s.material());
            out.writeUTF(s.source());
            out.writeInt(s.slot());
            out.writeLong(s.batch());
            out.writeLong(s.actual());
            out.writeLong(s.reserved());
            out.writeLong(s.progress());
            out.writeLong(s.total());
            out.writeUTF(s.progressUnit());
            out.writeBoolean(s.paid());
            out.writeInt(s.zoneSeconds());
            out.writeLong(s.epoch());
            var link = s.link();
            out.writeBoolean(link != null);
            if (link != null) {
                uuid(out, link.order());
                uuid(out, link.plan());
                uuid(out, link.dispatch());
                uuid(out, link.buffer());
                uuid(out, link.controller());
                // No menu token, grid reference, AE stack or action is persisted.
            }
            reading(out, e.first);
            out.writeBoolean(!e.first.equals(e.latest));
            if (!e.first.equals(e.latest)) reading(out, e.latest);
            out.writeBoolean(e.result != Reading.NONE);
            if (e.result != Reading.NONE) reading(out, e.result);
            out.writeBoolean(e.paymentKnown);
            if (e.paymentKnown) out.writeBoolean(e.settlement);
            out.writeBoolean(e.balanceOwner != null);
            if (e.balanceOwner != null) uuid(out, e.balanceOwner);
            out.writeUTF(e.role.name());
            out.writeUTF(e.received);
            out.writeUTF(e.minimum);
            out.writeUTF(e.maximum);
        }
        return true;
    }
    private void readDevice(DataInputStream in, int schema) throws IOException {
        var book = ledger;
        var c = book.clock;
        var site = new Site(uuid(in), string(in), in.readLong(), string(in));
        int lost = in.readInt();
        if (lost < 0 || book.devices.containsKey(site.id())) throw new IOException("duplicate");
        var runs = new ArrayDeque<Span>();
        long end = 0;
        for (long start = in.readLong(); start != -1; start = in.readLong()) {
            if (runs.size() >= 1025 || start < end || start < 1) throw new IOException("run");
            end = in.readLong();
            if (end <= start || end > c.tick) throw new IOException("clock");
            var mode = Mode.valueOf(string(in));
            var reason = reason(in);
            boolean continued = schema >= 2 && in.readBoolean();
            if (end > c.first) runs.addLast(new Span(Math.max(start, c.first), end, mode, reason, continued));
        }
        int count = in.readInt();
        if (count < 0 || count > MAX_HISTORY + MAX_LIVE) throw new IOException("events");
        var events = new ArrayList<Event>();
        var ids = new HashSet<Long>();
        for (int i = 0; i < count; i++) {
            long id = in.readLong();
            if (id <= 0 || id > book.next || book.archived.containsKey(id) || !ids.add(id)) throw new IOException("id");
            var task = uuid(in);
            var phase = Phase.valueOf(string(in));
            var reason = reason(in);
            long start = in.readLong(), at = in.readLong(), lastAt = in.readLong(), ended = in.readLong();
            long elapsed = in.readLong(), ticks = in.readLong(), attempts = in.readLong();
            var endState = End.valueOf(string(in));
            if (start <= 0 || start > c.tick || at <= 0 || lastAt < at || ended < lastAt || ended > c.now
                    || elapsed < 0 || elapsed > ended - at || ticks < 0 || attempts < 1 || endState == End.OPEN)
                throw new IOException("event");
            var name = string(in);
            var recipe = string(in);
            var type = string(in);
            var material = string(in);
            var source = string(in);
            int slot = in.readInt();
            long batch = in.readLong(), actual = in.readLong(), reserved = in.readLong(), done = in.readLong(), total = in.readLong();
            String unit = string(in);
            boolean paid = in.readBoolean();
            int zone = in.readInt();
            if (zone < -64800 || zone > 64800) throw new IOException("zone");
            long epoch = in.readLong();
            var link = in.readBoolean() ? new Link(uuid(in), uuid(in), uuid(in), uuid(in), uuid(in), 0) : null;
            var scene = new Scene(name, recipe, type, material, source, slot, batch, actual, reserved, done, total, unit, paid, link, zone, epoch);
            var event = new Event(id, task, phase, reason, start, at, scene, reading(in));
            event.latest = in.readBoolean() ? reading(in) : event.first;
            event.result = in.readBoolean() ? reading(in) : Reading.NONE;
            if (schema >= 2) {
                event.paymentKnown = in.readBoolean();
                if (event.paymentKnown) event.settlement = in.readBoolean();
                if (in.readBoolean()) event.balanceOwner = uuid(in);
            }
            if (schema >= 3) {
                event.role = Role.valueOf(string(in));
                event.received = digits(in);
                event.minimum = digits(in);
                event.maximum = digits(in);
            }
            event.outcome = endState;
            event.lastAt = lastAt;
            event.endedAt = ended;
            event.attempts = attempts;
            event.ticks = ticks;
            event.elapsed = elapsed;
            event.bytes += event.latest.bytes() + event.result.bytes() + event.extraBytes();
            events.add(event);
        }
        if (in.available() != 0 || book.spans + runs.size() > MAX_SPANS) throw new IOException("depth");
        var d = book.device(site);
        if (d == null) return;
        d.lost = lost;
        if (!runs.isEmpty()) {
            d.spans = runs;
            book.spans += runs.size();
            d.touched = c.wall(runs.getLast().end());
            for (var s : runs) if (s.mode() == Mode.BLOCKED || s.mode() == Mode.PARTIAL) {
                d.index();
                d.impact = c.wall(s.end());
            }
        }
        for (var e : events.reversed()) {
            d.store(e);
            d.touched = Math.max(d.touched, e.endedAt);
        }
    }
    private static void span(DataOutputStream out, long start, long end, Mode mode, Reason reason, boolean continued) throws IOException {
        out.writeLong(start);
        out.writeLong(end);
        out.writeUTF(mode.name());
        out.writeUTF(reason.name());
        out.writeBoolean(continued);
    }
    private static void uuid(DataOutputStream out, UUID id) throws IOException {
        out.writeLong(id.getMostSignificantBits());
        out.writeLong(id.getLeastSignificantBits());
    }
    private static UUID uuid(DataInputStream in) throws IOException { return new UUID(in.readLong(), in.readLong()); }
    private static String string(DataInputStream in) throws IOException {
        var s = in.readUTF();
        if (s.length() > 320) throw new IOException("field");
        return s;
    }
    private static Reason reason(DataInputStream in) throws IOException {
        try { return Reason.valueOf(string(in)); }
        catch (IllegalArgumentException unknown) { return Reason.UNKNOWN; }
    }
    private static void reading(DataOutputStream out, Reading r) throws IOException {
        out.writeUTF(r.required());
        out.writeUTF(r.available());
        out.writeUTF(r.reserve());
        out.writeUTF(r.threshold());
        out.writeUTF(r.unit());
        out.writeLong(r.inserted());
        out.writeLong(r.remaining());
        out.writeLong(r.storable());
        out.writeDouble(r.ae());
    }
    private static Reading reading(DataInputStream in) throws IOException {
        return new Reading(digits(in), digits(in), digits(in), digits(in), string(in),
                in.readLong(), in.readLong(), in.readLong(), in.readDouble());
    }
    private static String digits(DataInputStream in) throws IOException {
        String value = string(in);
        for (int i = 0; i < value.length(); i++)
            if (value.charAt(i) < '0' || value.charAt(i) > '9') throw new IOException("invalid amount");
        return value;
    }
}
