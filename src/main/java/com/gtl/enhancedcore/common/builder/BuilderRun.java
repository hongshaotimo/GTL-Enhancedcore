package com.gtl.enhancedcore.common.builder;

import appeng.api.stacks.AEItemKey;

import com.gtl.enhancedcore.common.util.BlockReplacementTransaction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static com.gtl.enhancedcore.common.builder.BuilderMotion.*;
import static com.gtl.enhancedcore.common.builder.BuilderMenu.text;

final class BuilderRun {
    private static final int PAGE_BUDGET = 8192, MAX_OUTSTANDING = 8192;
    private static final long PLACE_NANOS = 5_000_000, PAGE_NANOS = 2_000_000;
    private static final class Feed {
        final ServerPlayer player;
        long stream, lastReplay, stamp;
        int cursor, placed, launched;
        Phase phase;
        boolean initial;
        Feed(ServerPlayer player, long stream) { this.player = player; this.stream = stream; }
    }

    private final BuilderBlockEntity builder;
    private final ServerLevel level;
    private final BuilderPlan plan;
    private final boolean creative;
    private final int lift, hold, travel, interval, batch, capacity, placeLimit, slots, dwell, flightCap;
    private final double nominalRate;
    private double launchRate, credit;
    private final Form form;
    private final Vec3 roof;
    private final AABB observerBounds;
    private final int observerRangeSq;
    private final Map<ServerPlayer, Feed> watchers = new IdentityHashMap<>();
    private final ArrayDeque<Feed> roundRobin = new ArrayDeque<>();
    // Ordinals in [done, due) are ready for placement, [due, launched) are in transit/settling,
    // [launched, min(total, done + slots)) are still rising or waiting. Only the first two may land.
    private final long[] refill, departures;
    final long id;
    private long start, summonDone, arrayDone;
    private boolean priming = true, discovered;
    private long nextScan, streamSerial;
    private int done, due, launched, waveFirst;
    private long waveTick = Long.MIN_VALUE;
    private Phase phase = Phase.SUMMON;

    BuilderRun(BuilderBlockEntity builder, ServerLevel level, BuilderPlan plan, boolean creative, long id) {
        this.builder = builder;
        this.level = level;
        this.plan = plan;
        this.creative = creative;
        this.id = id;
        lift = builder.scale(BuilderConfig.LIFT.get());
        hold = builder.scale(BuilderConfig.HOLD.get());
        travel = builder.scale(BuilderConfig.DELIVERY.get());
        int baseInterval = BuilderConfig.INTERVAL.get(), ceiling = BuilderConfig.PLACEMENTS.get();
        interval = builder.scale(baseInterval);
        capacity = BuilderConfig.CAPACITY.get();
        slots = Math.min(capacity, plan.size());
        int adaptive = (int) Math.min((long) ceiling * baseInterval, Math.ceilDiv((long) plan.size() * baseInterval, 240L));
        batch = Math.max(BuilderConfig.PER_TICK.get(), adaptive);
        placeLimit = Math.min(ceiling, 2 * Math.ceilDiv(batch, interval));
        nominalRate = Math.min(placeLimit, (double) batch / interval);
        // No service observations exist during the first travel time. Probe at square-root scale,
        // rather than issuing a full travel horizon at the configured maximum on credit.
        launchRate = Math.min(nominalRate, Math.max(1, Math.sqrt(nominalRate)));
        flightCap = slots < 256 ? slots : Math.min(MAX_OUTSTANDING, slots / 2);
        dwell = Math.max(4, builder.scale(12));
        departures = new long[slots];
        refill = slots < plan.size() ? new long[slots] : null;
        form = BuilderForms.choose(level, plan.controller, plan.required, builder.form());
        var bounds = plan.structureBounds();
        roof = new Vec3((bounds.minX + bounds.maxX) * .5, bounds.maxY, (bounds.minZ + bounds.maxZ) * .5);
        double extent = new Field(form, slots, 0, 0, 0).formationExtent();
        var arrayBounds = new AABB(roof.x - extent, roof.y, roof.z - extent, roof.x + extent, roof.y + extent, roof.z + extent);
        observerBounds = bounds.minmax(arrayBounds).minmax(new AABB(builder.getBlockPos()));
        int radius = BuilderWire.observationRadius(slots);
        observerRangeSq = radius * radius;
        startAt(level.getGameTime() + 4);
    }

    private void startAt(long tick) {
        start = tick;
        summonDone = start + Math.min(5, slots - 1) + lift;
        arrayDone = summonDone + hold;
    }

    Form form() { return form; }
    Phase phase() { return phase; }
    boolean creative() { return creative; }
    int progress() { return (int) (done * 100L / plan.size()); }
    int placed() { return done; }

    static List<BuilderWire.Need> missing(BuilderSupply supply, Map<AEItemKey, Integer> required) {
        List<BuilderWire.Need> needs = new ArrayList<>();
        required.forEach((item, count) -> {
            int missing = count - supply.extract(item, count, true);
            if (missing > 0) needs.add(new BuilderWire.Need(item, missing));
        });
        return needs;
    }

    void tick(ServerPlayer player, long now) {
        if (creative && !player.isCreative()) { builder.stop(text("creative_ended"), List.of(), true); return; }
        if (!plan.stillCurrent(player)) { builder.stop(text("target_changed"), List.of(), true); return; }
        if (priming) { send(phase, now); return; }
        Phase next = now < summonDone ? Phase.SUMMON : now < arrayDone ? Phase.ARRAY : Phase.SEND;
        if (next != phase) {
            phase = next;
            if (phase == Phase.ARRAY) builder.cue(form);
        }
        due = through(departures, due, launched, now - travel - SETTLE_TICKS);
        int before = done;
        long begin = System.nanoTime();
        while (done < due && done - before < placeLimit) {
            if (done != before && System.nanoTime() - begin >= PLACE_NANOS) break;
            var entry = plan.entry(done);
            boolean placedBlock = place(player, entry);
            if (builder.wasInterrupted(this)) return;
            if (!placedBlock) { builder.stop(text("blocked", entry.pos().toShortString()), List.of(), true); return; }
            done++;
        }
        long placeNanos = System.nanoTime() - begin;
        if (done != before) {
            if (done == plan.size()) { builder.stop(text("finished", done, plan.unresolved()), List.of(), false); return; }
            if (refill != null) {
                int n = Math.min(done, plan.size() - slots) - before;
                if (n > 0) {
                    int at = before % slots, tail = Math.min(n, slots - at);
                    Arrays.fill(refill, at, at + tail, now + 4);
                    Arrays.fill(refill, 0, n - tail, now + 4);
                }
            }
            if (!creative) builder.setChanged();
        }
        if (phase == Phase.SEND) dispatch(now, done - before, placeNanos);
        send(phase, now);
    }

    /** Exclusive end of the eligible prefix in an ordinal-ordered (wrapped) tick ring. */
    private int through(long[] ring, int first, int end, long cutoff) {
        if (first == end || ring[(end - 1) % slots] <= cutoff) return end;
        if (ring[first % slots] > cutoff) return first;
        while (first < end) {
            int mid = first + (end - first) / 2;
            if (ring[mid % slots] <= cutoff) first = mid + 1; else end = mid;
        }
        return first;
    }

    private void dispatch(long now, int completed, long spent) {
        int debt = due - done, horizon = travel + SETTLE_TICKS;
        if (completed > 0) {
            // A drained queue is not a low-throughput sample: estimate available service from the
            // measured cost. A nonempty due queue *is* a saturated sample; fall quickly, probe up slowly.
            double sample = debt > 0 ? completed : completed * (.90 * PLACE_NANOS / Math.max(1L, spent));
            double target = Math.min(nominalRate, Math.max(.05, sample));
            if (target < launchRate) launchRate += (target - launchRate) * .5;
            else launchRate += Math.min((target - launchRate) * .10, launchRate / horizon);
        }
        // Never save up a burst while blocked. Count overdue blocks in the outstanding cap as well.
        credit += launchRate;
        int tokens = (int) credit;
        credit -= tokens;
        if (tokens == 0 || debt > Math.max(2, Math.ceil(launchRate * 2))
                || (debt != 0 && now - departures[done % slots] > horizon + 2L)) return;
        int budget = Math.min(flightCap, Math.max(1, (int) Math.ceil(launchRate * (horizon + 2))));
        int n = Math.min(tokens, budget - (launched - done));
        if (n <= 0) return;
        int end = (int) Math.min(plan.size(), (long) launched + n);
        // budget <= slots, so end <= done + slots. The opening has already lifted and held.
        if (end > slots) end = through(refill, Math.max(launched, slots), end, now - lift - dwell);
        if (end == launched) return;
        waveFirst = launched;
        waveTick = now;
        int at = launched % slots, tail = Math.min(end - launched, slots - at);
        Arrays.fill(departures, at, at + tail, now);
        Arrays.fill(departures, 0, end - launched - tail, now);
        launched = end;
    }

    private boolean inView(ServerPlayer player) { return observerBounds.distanceToSqr(player.position()) <= observerRangeSq; }

    void replay(ServerPlayer player, long stream) {
        Feed f = watchers.get(player);
        long now = level.getGameTime();
        if (f == null || stream != f.stream || now < f.lastReplay || !inView(player)) return;
        f.lastReplay = now + 80;
        f.stream = ++streamSerial;
        f.cursor = done;
        f.phase = null;
        f.initial = false;
    }

    private void control(Feed f, Phase status, long now) {
        BuilderWire.show(f.player, new BuilderWire.Show(builder.getBlockPos(), id, now, start, status, form,
                lift, capacity, slots, done, plan.size(), arrayDone, interval, batch, travel,
                level.dimension().location(), f.stream, f.phase == null, priming,
                waveTick == now ? waveFirst : launched, launched, roof.x, roof.y, roof.z));
        f.launched = launched;
        f.placed = done;
        f.cursor = Math.max(f.cursor, done);
        f.stamp = now;
        f.phase = status;
    }

    void send(Phase status, long now) {
        boolean ended = status == Phase.CANCEL || status == Phase.DONE;
        if (!ended && now >= nextScan) {
            nextScan = now + 8;
            for (ServerPlayer player : level.players()) {
                if (!inView(player) || watchers.containsKey(player)) continue;
                Feed f = new Feed(player, ++streamSerial);
                f.initial = !discovered;
                watchers.put(player, f);
                roundRobin.addLast(f);
            }
        }
        discovered = true;
        for (var it = roundRobin.iterator(); it.hasNext();) {
            Feed f = it.next();
            boolean here = !f.player.isRemoved() && f.player.serverLevel() == level;
            if (ended || !here || !inView(f.player)) {
                if (here) control(f, ended ? status : Phase.CANCEL, now);
                it.remove(); watchers.remove(f.player);
            } else if (status != f.phase || done != f.placed || launched != f.launched || now - f.stamp >= 12) {
                control(f, status, now);
            }
        }
        // Independent observers share one bounded encoder budget. Reliable ordered PLAY traffic means
        // no periodic full-window refresh. A new observer starts at the currently committed prefix.
        long deadline = System.nanoTime() + PAGE_NANOS;
        int sent = 0, idle = 0;
        while (idle < roundRobin.size() && sent < PAGE_BUDGET && (sent == 0 || System.nanoTime() < deadline)) {
            Feed f = roundRobin.removeFirst();
            roundRobin.addLast(f);
            if (priming && !f.initial) { idle++; continue; }
            int end = (int) Math.min(plan.size(), (long) f.placed + slots);
            int n = Math.min(Math.min(BuilderWire.PAGE_SIZE, PAGE_BUDGET - sent), end - f.cursor);
            if (n <= 0) { idle++; continue; }
            int first = f.cursor;
            long[] targets = new long[n]; int[] states = new int[n];
            for (int i = 0; i < n; i++) {
                targets[i] = plan.packedTarget(first + i);
                states[i] = plan.stateId(first + i);
            }
            int from = Math.max(first, slots), r = Math.max(0, first + n - from);
            long[] appears = new long[r];
            if (r != 0) {
                int at = from % slots, tail = Math.min(r, slots - at);
                System.arraycopy(refill, at, appears, 0, tail);
                System.arraycopy(refill, 0, appears, tail, r - tail);
            }
            // A joining/lagging observer gets historical departure ticks only for this page's
            // already-launched prefix. Future admissions travel in a single ordinal range per tick.
            int flying = Math.min(n, Math.max(0, launched - first));
            long[] flown = new long[flying];
            if (flying != 0) {
                int at = first % slots, tail = Math.min(flying, slots - at);
                System.arraycopy(departures, at, flown, 0, tail);
                System.arraycopy(departures, 0, flown, tail, flying - tail);
            }
            BuilderWire.page(f.player, new BuilderWire.Page(builder.getBlockPos(), id, f.stream, first, targets, states, appears, flown));
            f.cursor += n; sent += n; idle = 0;
        }
        // All initially present viewers receive the complete opening before the shared clock starts.
        // Later arrivals neither hold the show nor make established observers reassemble the array.
        if (priming && !ended) {
            for (Feed f : roundRobin) if (f.initial && f.cursor < slots) return;
            priming = false;
            startAt(now + 4);
            for (Feed f : roundRobin) control(f, status, now);
        }
    }

    private boolean place(ServerPlayer player, BuilderPlan.Entry entry) {
        BlockPos pos = entry.pos();
        if (!BuilderSupply.allowed(level, player, pos, true)) return false;
        if (!level.getBlockState(pos).isAir()) {
            if (!plan.alreadyFits(entry)) return false;
            if (!creative) builder.release(entry.material(), true);
            return true;
        }
        var state = entry.state();
        if (!state.canSurvive(level, pos) || !level.isUnobstructed(state, pos, CollisionContext.empty())) return false;
        var result = BlockReplacementTransaction.replace(level, player, pos, state, entry.material().toStack(),
                () -> !builder.wasInterrupted(this) && (creative || builder.release(entry.material(), false)));
        return result == BlockReplacementTransaction.Result.PLACED || result == BlockReplacementTransaction.Result.PLACED_WITH_WARNING;
    }
}
