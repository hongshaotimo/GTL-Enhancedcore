package com.gtl.enhancedcore.client.builder;

import com.gtl.enhancedcore.common.builder.BuilderWire;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static com.gtl.enhancedcore.common.builder.BuilderMotion.Phase.*;

/** Client main thread only. Only [first(), limit()) is drawable; an unsent page is never a model. */
public final class BuilderWindow {
    private static final Map<BlockPos, BuilderWindow> WINDOWS = new HashMap<>();
    private static final Collection<BuilderWindow> ACTIVE = Collections.unmodifiableCollection(WINDOWS.values());
    private static final Map<BlockPos, Mark> MARKS = new HashMap<>();
    private static ClientLevel world;
    private static long lastExpiry = Long.MIN_VALUE;

    // A retired stream may neither repopulate a canceled show nor rewind a re-entering observer.
    private static final class Mark {
        long id, stream, keepUntil, nextRequest;
        boolean retired, terminal;
        int compare(BuilderWire.Show s) {
            return s.id() == id ? Long.compare(s.stream(), stream) : Long.compare(s.id(), id);
        }
        void request(BuilderWire.Show s, long now) {
            if (now >= nextRequest) { nextRequest = now + 40; BuilderWire.replay(s); }
        }
    }

    private BuilderWire.Show show;
    private final long[] targets, refill, departures;
    private final int[] states;
    private long received;
    private int limit;

    private BuilderWindow(BuilderWire.Show show, long now) {
        this.show = show;
        targets = new long[show.count()];
        states = new int[targets.length];
        departures = new long[targets.length];
        refill = show.total() > targets.length ? new long[targets.length] : null;
        received = now;
        limit = show.placed();
    }

    public static Collection<BuilderWindow> active() { syncWorld(); return ACTIVE; }
    public BuilderWire.Show show() { return show; }
    public long receivedTick() { return received; }
    public int first() { return show.placed(); }
    public int limit() { return show.priming() ? first() : limit; }
    public int placed() { return show.placed(); }
    // The renderer walks the ring sequentially. Public ordinal accessors remain for random access.
    int slotCount() { return targets.length; }
    int stateAtSlot(int slot) { return states[slot]; }
    long targetAtSlot(int slot) { return targets[slot]; }
    public int stateId(int index) { return stateAtSlot(index % states.length); }
    public BlockState state(int index) { return Block.stateById(stateId(index)); }
    public long packedTarget(int index) { return targetAtSlot(index % targets.length); }
    public int x(int index) { return BlockPos.getX(packedTarget(index)); }
    public int y(int index) { return BlockPos.getY(packedTarget(index)); }
    public int z(int index) { return BlockPos.getZ(packedTarget(index)); }
    public long appear(int index) { return appearAtSlot(index, index % targets.length); }
    long appearAtSlot(int index, int slot) { return index < targets.length ? show.start() + index % 6 : refill[slot]; }
    /** Long.MAX_VALUE means the server has not released this ordinal from formation. */
    public long depart(int index) { return departAtSlot(index, index % targets.length); }
    long departAtSlot(int index, int slot) { return index < show.launched() ? departures[slot] : Long.MAX_VALUE; }
    public long land(int index) {
        long tick = depart(index);
        return tick == Long.MAX_VALUE ? tick : tick + show.travel();
    }

    public static void clear() {
        WINDOWS.clear(); MARKS.clear(); world = null; lastExpiry = Long.MIN_VALUE;
    }

    private static ClientLevel syncWorld() {
        ClientLevel level = Minecraft.getInstance().level;
        if (world != level) { clear(); world = level; }
        return level;
    }

    public static void expire(long clientGameTime) {
        if (syncWorld() == null || lastExpiry == clientGameTime) return;
        lastExpiry = clientGameTime;
        WINDOWS.values().removeIf(w -> {
            if (clientGameTime - w.received <= 60) return false;
            Mark m = MARKS.get(w.show.pos());
            m.retired = true;
            m.keepUntil = clientGameTime + 240;
            return true;
        });
        MARKS.entrySet().removeIf(e -> clientGameTime > e.getValue().keepUntil && !WINDOWS.containsKey(e.getKey()));
    }

    private static void gap(BuilderWire.Show s, long now) {
        WINDOWS.remove(s.pos()); // hide this stream rather than draw stale ordinals until repair arrives
        Mark mark = MARKS.get(s.pos());
        mark.retired = true;
        mark.request(s, now);
    }

    public static void accept(BuilderWire.Show s) {
        ClientLevel level = syncWorld();
        if (level == null || !level.dimension().location().equals(s.dimension()) || s.capacity() < 1
                || s.capacity() > BuilderWire.MAX_WINDOW || s.count() < 1 || s.count() != Math.min(s.capacity(), s.total())
                || s.placed() < 0 || s.placed() > s.launched() || s.launched() > s.total()
                || s.launched() > (long) s.placed() + s.count() || s.waveFirst() < 0 || s.waveFirst() > s.launched()
                || s.batch() < 1 || s.interval() < 1 || s.travel() < 1) return;
        long now = level.getGameTime();
        Mark mark = MARKS.computeIfAbsent(s.pos(), ignored -> new Mark());
        int cmp = mark.compare(s);
        if (cmp < 0) return;
        BuilderWindow w = WINDOWS.get(s.pos());
        if (cmp == 0 && w != null && (s.stamp() < w.show.stamp() || s.placed() < w.first()
                || s.launched() < w.show.launched() || s.open() || (!w.show.priming() && s.priming()))) return;
        boolean terminal = s.phase() == DONE || s.phase() == CANCEL;
        if (cmp > 0) {
            WINDOWS.remove(s.pos()); w = null;
            mark.id = s.id(); mark.stream = s.stream(); mark.retired = false; mark.terminal = false; mark.nextRequest = 0;
        }
        mark.keepUntil = now + 240;
        if (terminal) {
            WINDOWS.remove(s.pos()); mark.retired = true; mark.terminal = true;
        } else if (w != null) {
            // Live controls timestamp only the newly released contiguous range. An unseen row
            // instead receives its exact historical tick when its target page becomes available.
            int firstNew = Math.max(s.placed(), w.show.launched());
            if (firstNew < Math.min(s.waveFirst(), w.limit)) {
                gap(s, now); // never substitute this heartbeat's stamp for a missed departure
                return;
            }
            int from = Math.max(firstNew, s.waveFirst()), n = Math.min(s.launched(), w.limit) - from;
            if (n > 0) {
                int at = from % w.targets.length, tail = Math.min(n, w.targets.length - at);
                Arrays.fill(w.departures, at, at + tail, s.stamp());
                Arrays.fill(w.departures, 0, n - tail, s.stamp());
            }
            w.show = s; w.received = now; w.limit = Math.max(w.limit, s.placed());
        } else if (s.open() && !mark.retired) {
            WINDOWS.put(s.pos(), new BuilderWindow(s, now));
        } else if (!s.open() && !mark.terminal) {
            // For example, a respawn replaced ClientLevel while the server kept this observer.
            mark.request(s, now);
        }
    }

    public static void accept(BuilderWire.Page p) {
        if (syncWorld() == null) return;
        BuilderWindow w = WINDOWS.get(p.pos());
        if (w == null || w.show.id() != p.id() || w.show.stream() != p.stream()) return;
        long end = (long) p.first() + p.targets().length;
        if (p.first() < 0 || end > w.show.total() || end > (long) w.first() + w.targets.length
                || end <= w.limit || p.refill().length != Math.max(0L, end - Math.max(p.first(), w.targets.length))) return;
        if (p.first() > w.limit || p.flown().length != Math.max(0L, Math.min(end, w.show.launched()) - p.first())) {
            gap(w.show, world.getGameTime());
            return;
        }
        // Skip duplicate/retired prefixes and publish the exclusive end only after copying all columns.
        int skip = w.limit - p.first(), n = (int) end - w.limit;
        int at = w.limit % w.targets.length, tail = Math.min(n, w.targets.length - at);
        System.arraycopy(p.targets(), skip, w.targets, at, tail);
        System.arraycopy(p.targets(), skip + tail, w.targets, 0, n - tail);
        System.arraycopy(p.stateIds(), skip, w.states, at, tail);
        System.arraycopy(p.stateIds(), skip + tail, w.states, 0, n - tail);
        int from = Math.max(w.limit, w.targets.length), r = (int) end - from;
        if (r > 0) {
            int src = p.refill().length - r;
            at = from % w.targets.length; tail = Math.min(r, w.targets.length - at);
            System.arraycopy(p.refill(), src, w.refill, at, tail);
            System.arraycopy(p.refill(), src + tail, w.refill, 0, r - tail);
        }
        int flying = p.flown().length - skip;
        if (flying > 0) {
            at = w.limit % w.targets.length; tail = Math.min(flying, w.targets.length - at);
            System.arraycopy(p.flown(), skip, w.departures, at, tail);
            System.arraycopy(p.flown(), skip + tail, w.departures, 0, flying - tail);
        }
        w.limit = (int) end;
    }
}
