package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultLedger.*;
import com.gtl.enhancedcore.common.faulthistory.FaultLedger.Device;
import static com.gtl.enhancedcore.common.faulthistory.FaultRuntime.*;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;

/** Lazy, round-robin queries over the incident index. No jobs while all lists are closed. */
final class FaultRanking {
    enum Sort { DOWN, COUNT, RECENT }
    record Row(UUID device, Reason reason, int count, long down, long recent, long partial, boolean live, boolean clipped) {}
    private static final ArrayDeque<FaultRanking> work = new ArrayDeque<>();
    static final int LIMIT = 256;
    private final WeakReference<ServerPlayer> viewer;
    private final WeakReference<MetaMachine> origin;
    private final FaultScope scope;
    private final Sort order;
    private final boolean active;
    private final long length;
    private final TreeSet<Row> rows;
    private long after, last, began, requested, checkedTick = -1;
    private boolean running;
    boolean clipped;
    long revision;
    private List<Row> displayed = List.of();

    FaultRanking(ServerPlayer p, MetaMachine m, FaultScope scope, Sort order, boolean active, long length) {
        viewer = new WeakReference<>(p);
        origin = new WeakReference<>(m);
        this.scope = scope;
        this.order = order;
        this.active = active;
        this.length = length;
        Comparator<Row> compare = switch (order) {
            case DOWN -> Comparator.comparingLong(Row::down);
            case COUNT -> Comparator.comparingInt(Row::count);
            case RECENT -> Comparator.comparingLong(Row::recent);
        };
        rows = new TreeSet<>(compare.reversed().thenComparing(Row::device));
    }
    void close() {
        if (running) work.remove(this);
        running = false;
        rows.clear();
        displayed = List.of();
    }
    boolean collecting() { return running; }
    boolean partial() { return clipped || running || book.incomplete(length); }
    void update() {
        requested = book.clock.tick;
        if (running || (began > 0 && book.clock.tick - began < 100 && revision == book.indexRevision)) return;
        if (work.size() >= 64) { clipped = true; return; }
        began = book.clock.tick;
        after = 0;
        last = book.recent.isEmpty() ? 0 : book.recent.lastKey();
        revision = book.indexRevision;
        clipped = false;
        rows.clear();
        running = true;
        work.addLast(this);
    }
    List<Row> result() {
        return running && displayed.isEmpty() ? List.copyOf(rows) : displayed;
    }
    private boolean advance() {
        var p = viewer.get();
        var home = origin.get();
        if (p == null || home == null || !p.isAlive() || p.hasDisconnected() || p.containerMenu != p.inventoryMenu
                || book.clock.tick - requested > 560 || checkedTick != book.clock.tick && !scope.valid(p, home)) {
            clipped = true;
            rows.clear();
            displayed = List.of();
            return false;
        }
        // Internal accumulation only. The outgoing page and each action revalidate every visible target.
        checkedTick = book.clock.tick;
        var item = book.recent.higherEntry(after);
        if (item == null || item.getKey() > last) {
            displayed = List.copyOf(rows);
            rows.clear();
            return false;
        }
        after = item.getKey();
        Device d = item.getValue();
        var m = FaultScope.attached(d);
        if (m == null || m != home && !scope.allows(p, m)) return true;
        Reason current = d.root();
        boolean live = current != Reason.UNKNOWN;
        if (active && !live) return true;
        var t = d.ranking(length);
        Reason main = live ? current : t.main;
        long recent = t.recent;
        // A refused refund during a deliberate pause is a real task failure, but
        // no time in the pause can be charged as machine downtime. Include the
        // evidence without making up a whole-machine incident.
        if (t.incidents == 0 && t.local == 0) {
            var event = d.newestFault(book.clock.now - length, live);
            if (event == null && !live) return true;
            if (event != null) {
                recent = Math.max(recent, event.at);
                if (!live) main = event.reason;
            }
        }
        rows.add(new Row(d.site.id(), main, t.incidents, t.down,
                recent > 0 ? recent : book.clock.wall(d.changed), t.partial, live, t.clipped));
        if (rows.size() > LIMIT) { rows.pollLast(); clipped = true; }
        return true;
    }
    static boolean pending() { return !work.isEmpty(); }
    static void step() {
        var job = work.removeFirst();
        try {
            if (job.advance()) work.addLast(job);
            else job.running = false;
        } catch (RuntimeException unavailable) {
            job.close();
            job.clipped = true;
            failures++;
        }
    }
    static void clear() { work.clear(); }
}
