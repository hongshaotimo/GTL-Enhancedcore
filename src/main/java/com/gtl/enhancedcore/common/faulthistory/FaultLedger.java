package com.gtl.enhancedcore.common.faulthistory;

import java.util.*;
import java.lang.ref.WeakReference;

/** Server-thread state. The book never owns a world, player, inventory, recipe or machine. */
final class FaultLedger {
    static final int MAX_DEVICES = 4096, MAX_HISTORY = 32, MAX_LIVE = 128;
    static final int MAX_CLOSED = 16384, MAX_ACTIVE = 8192, MAX_SPANS = 131072;
    static final int MAX_MEMORY = 32 << 20;
    static final UUID MACHINE = new UUID(0, 0);
    enum Mode { UNKNOWN, WORK, PARTIAL, BLOCKED, IDLE, QUEUE, PAUSED }
    enum Phase { PREPARE, RUN, OUTPUT, RETURN, REFUND, STRUCTURE, CONTROL }
    enum End { OPEN, RECOVERED, ACCEPTING, CHANGED, CANCELLED, REPLACED, INTERRUPTED, REMOVED, SNAPSHOT, SWITCHED }
    enum Role { UNSPECIFIED, PRODUCT, SECONDARY, LEFTOVER, REFUND, MIXED }
    enum Reason {
        UNKNOWN, STALLED, MULTIPLE, VOLTAGE, INPUT_RATE, ENERGY, SUPPLY, PAYMENT, GENERATION, LOCAL_SHARED,
        GRID_OFFLINE, GRID_OWNER, GRID_LOW, GRID_RESERVE, GRID_RESUME, GRID_SHARED, GRID_PAYMENT,
        ME_OFFLINE, ME_NODE, ME_DENIED, ME_POWER, ME_STORAGE, ME_LIMIT, ME_REJECTED,
        INGREDIENT, FLUID, CATALYST, TOOL, CIRCUIT, OUTPUT, BYPRODUCT, LEFTOVER, REFUND,
        STRUCTURE, PARTS, DISABLED, REDSTONE, LOCK, MODE, TEMPERATURE, CLEANROOM, DIMENSION,
        GRAVITY, ENVIRONMENT, COMPUTATION, RESEARCH, CONTINUOUS, CONDITION, PATTERN,
        FINGERPRINT, RECIPE, HALTED, ME_BINDING;
        boolean control() { return this == DISABLED || this == REDSTONE || this == MODE || this == PATTERN || this == FINGERPRINT; }
        String key() { return name().toLowerCase(Locale.ROOT); }
    }

    // Called only for a negative decision by the real reserve policy.
    static Reason gridDenial(java.math.BigInteger cost, java.math.BigInteger balance, java.math.BigInteger floor) {
        if (balance.compareTo(cost) < 0) return Reason.GRID_LOW;
        return balance.subtract(cost).compareTo(floor) < 0 ? Reason.GRID_RESERVE : Reason.GRID_RESUME;
    }

    record Site(UUID id, String dimension, long pos, String type) {}
    record Refund(Object material) {}
    /** The immutable values used for an actual decision, not a later inspection of the machine. */
    record Reading(String required, String available, String reserve, String threshold, String unit,
                   long inserted, long remaining, long storable, double ae) {
        static final Reading NONE = new Reading("", "", "", "", "", -1, -1, -1, Double.NaN);
        static Reading amount(String need, String have, String unit) {
            return new Reading(need, have, "", "", unit, -1, -1, -1, Double.NaN);
        }
        int bytes() { return 112 + 2 * (required.length() + available.length() + reserve.length() + threshold.length() + unit.length()); }
    }
    /** A reference can be resolved only against the original live network and dispatch. */
    record Link(UUID order, UUID plan, UUID dispatch, UUID buffer, UUID controller, long generation) {}
    record Scene(String name, String recipe, String recipeType, String material, String source,
                 int slot, long batch, long actual, long reserved, long progress, long total,
                 String progressUnit, boolean paid, Link link, int zoneSeconds, long epoch) {
        int bytes() {
            return 608 + 2 * (name.length() + recipe.length() + recipeType.length() + material.length()
                    + source.length() + progressUnit.length());
        }
    }

    static final class Event {
        final long id;
        final UUID task;
        final Phase phase;
        final Reason reason;
        final long start, at;
        final Scene scene;
        final Reading first;
        long last, until, lastAt, endedAt, attempts = 1;
        long elapsed, ticks, observedAt, ticksAt;
        int bytes;
        Reading latest, result = Reading.NONE;
        End outcome = End.OPEN;
        // Once detached the evidence remains readable but cannot itself confer any capability.
        WeakReference<Object> material, source, job, admission;
        UUID balanceOwner;
        boolean settlement, paymentKnown;
        Role role = Role.UNSPECIFIED;
        String received = "", minimum = "", maximum = "";
        Event(long id, UUID task, Phase phase, Reason reason, long start, long at, Scene scene, Reading first) {
            this.id = id;
            this.task = task;
            this.phase = phase;
            this.reason = reason;
            this.start = last = start;
            this.at = lastAt = at;
            this.scene = scene;
            this.first = latest = first;
            extrema(first);
            bytes = scene.bytes() + first.bytes() + 448;
        }
        boolean open() { return outcome == End.OPEN; }
        boolean fault() { return !reason.control(); }
        long elapsed(FaultClock clock) { return open() ? elapsed + (clock.elapsed() - observedAt) : elapsed; }
        long ticks(FaultClock clock) { return open() ? ticks + (clock.effective() - ticksAt) : ticks; }
        void sample(FaultClock clock) {
            elapsed += clock.elapsed() - observedAt;
            ticks += clock.effective() - ticksAt;
            observedAt = clock.elapsed();
            ticksAt = clock.effective();
            last = clock.tick;
        }
        void retry(FaultClock clock, Reading reading) {
            sample(clock);
            lastAt = clock.now;
            if (attempts < Long.MAX_VALUE) attempts++;
            if (reading != null && reading != latest && !latest.equals(reading)) {
                latest = reading;
                extrema(reading);
            }
        }
        private static boolean less(String a, String b) {
            return a.length() < b.length() || a.length() == b.length() && a.compareTo(b) < 0;
        }
        private void extrema(Reading r) {
            if (r.unit.equals(first.unit)) {
                if (!r.available.isEmpty() && (minimum.isEmpty() || less(r.available, minimum))) minimum = r.available;
                if (!r.required.isEmpty() && (maximum.isEmpty() || less(maximum, r.required))) maximum = r.required;
            }
        }
        int extraBytes() { return 2 * (received.length() + minimum.length() + maximum.length()); }
        void close(FaultClock clock, End end, Reading result) {
            sample(clock);
            outcome = end;
            until = clock.tick;
            endedAt = clock.now;
            this.result = result;
        }
    }

    // Missing callbacks end time coverage, not a confirmed outage. Persist that distinction.
    record Span(long start, long end, Mode mode, Reason reason, boolean continued) {}
    static final class Totals {
        final long[] times = new long[Mode.values().length];
        final long[] reasons = new long[Reason.values().length];
        long observed, ticks, down, recent, partial, lastEnd = -1;
        int incidents, local;
        boolean clipped, previousFault;
        Reason main = Reason.UNKNOWN;
        long work() { return times[Mode.WORK.ordinal()] + times[Mode.PARTIAL.ordinal()]; }
        int rate() { return observed == 0 ? -1 : (int)((work() * 1000 + observed / 2) / observed); }
        void add(FaultClock c, FaultClock.Window range, long from, long to, Mode mode, Reason reason, boolean continued) {
            if (mode == Mode.UNKNOWN || to <= range.firstTick() || to <= from || from > range.lastTick()) return;
            long ms = c.overlap(range, from, to);
            if (ms == 0 && (c.wall(to) <= range.from() || c.wall(from) >= range.to())) return;
            ticks += c.ticks(Math.max(range.firstTick(), from), Math.min(to, range.lastTick()));
            observed += ms;
            times[mode.ordinal()] += ms;
            boolean fault = mode == Mode.BLOCKED || mode == Mode.PARTIAL;
            if (fault) {
                if (!previousFault || lastEnd != from && !continued) {
                    if (mode == Mode.BLOCKED) incidents++;
                    else local++;
                    recent = c.wall(from);
                } else if (mode == Mode.BLOCKED && !lastDown) {
                    incidents++;
                    recent = c.wall(from);
                } else if (mode == Mode.PARTIAL && lastDown) local++;
                if (mode == Mode.BLOCKED) {
                    down += ms;
                    reasons[reason.ordinal()] += ms;
                    if (reasons[reason.ordinal()] > reasons[main.ordinal()] || main == Reason.UNKNOWN) main = reason;
                } else {
                    partial += ms;
                    if (main == Reason.UNKNOWN) main = reason;
                }
            }
            lastDown = mode == Mode.BLOCKED;
            previousFault = fault;
            lastEnd = to;
        }
        private boolean lastDown;
    }

    /** One slot for each failed operation. A return key is a complete, bounded AE identity. */
    private static final class Failures {
        Event plain;
        Object preparation;
        HashMap<Object, Event> outputs;
        boolean empty() { return plain == null && (outputs == null || outputs.isEmpty()); }
    }
    static final Comparator<Event> NEWEST = Comparator.comparing(Event::open).reversed()
            .thenComparing(Comparator.comparingLong((Event event) -> event.at).reversed())
            .thenComparing(Comparator.comparingLong((Event event) -> event.id).reversed());

    final FaultClock clock;
    final LinkedHashMap<UUID, Device> devices = new LinkedHashMap<>(64, .75f, true);
    final NavigableMap<Long, Device> recent = new TreeMap<>();
    final LinkedHashMap<Long, Device> archived = new LinkedHashMap<>();
    // An IV task UUID is unique only within its buffer. Keep the live job identity weak,
    // and retain the UUID, dispatch and buffer as the immutable fields for old evidence.
    static final class JobRef extends WeakReference<Object> {
        final Device host;
        final UUID id;
        JobRef(Device host, Object job, UUID id) {
            super(job);
            this.host = host;
            this.id = id;
        }
    }
    final Map<Object, JobRef> disrupted = new WeakHashMap<>();
    long next, indexRevision, dropped, lastDrop;
    int active, memory, spans;
    FaultLedger(FaultClock clock) { this.clock = clock; }

    void drop() {
        if (dropped < Long.MAX_VALUE) dropped++;
        lastDrop = clock.now;
    }
    boolean incomplete(long window) {
        return dropped > 0 && (lastDrop == 0 || lastDrop > clock.now - window);
    }

    Device device(Site site) {
        var old = devices.get(site.id);
        if (old != null) {
            if (old.site.equals(site)) return old;
            // A duplicate persistent id at a different address is never an alias.
            drop();
            return null;
        }
        if (devices.size() >= MAX_DEVICES) {
            Device first = null;
            int checked = 0;
            for (var candidate : devices.values()) {
                if (candidate.activeCount == 0 && (candidate.attached == null || candidate.attached.get() == null)) {
                    first = candidate;
                    break;
                }
                if (++checked == 12) break;
            }
            if (first == null) {
                // Avoid cycling through the same attached machines when the cap is reached.
                devices.get(devices.firstEntry().getKey());
                drop();
                return null;
            }
            evict(first);
            drop();
        }
        Device d = new Device(site);
        devices.put(site.id, d);
        return d;
    }

    private void evict(Device d) {
        devices.remove(d.site.id);
        d.evicted = true;
        while (d.closed != null && !d.closed.isEmpty()) d.discard();
        if (d.spans != null) spans -= d.spans.size();
        if (d.index != 0) recent.remove(d.index);
        indexRevision++;
    }

    final class Device {
        final Site site;
        WeakReference<Object> attached;
        boolean evicted;
        int lost, activeCount, tasks;
        long revision, index, touched, impact, changed, lastWork = -1, heartbeat, weakSince = -1;
        long lastIV = -1;
        private Totals cached;
        private long cachedAt, cachedRevision, cachedLength;
        Mode mode = Mode.UNKNOWN;
        Reason cause = Reason.UNKNOWN;
        ArrayDeque<Span> spans;
        ArrayDeque<Event> closed;
        private Map<Object, Failures> failures;
        private int[] causes;
        private int uniqueCauses;
        private Reason only;
        // Candidate evidence from GridProfile.check. Used only when the same attempt actually failed.
        long gridTick = -1;
        Reading grid;
        Reason gridReason;
        java.math.BigInteger charge, balance, floor, threshold;
        boolean gridSettlement, continued, idleAfterWork, missingLive;
        Object ordinaryRecipe;
        Device(Site site) { this.site = site; }

        void index() {
            if (index == 0) {
                index = ++next;
                recent.put(index, this);
                indexRevision++;
            }
        }

        void resolveIdle() {
            if (!idleAfterWork || heartbeat >= clock.tick) return;
            idleAfterWork = false;
            append(heartbeat + 1);
            changed = heartbeat + 1;
            mode = Mode.IDLE;
            cause = Reason.UNKNOWN;
            continued = false;
            revision++;
        }
        void transition(Mode nextMode, Reason reason) {
            long now = clock.tick;
            resolveIdle();
            idleAfterWork = false;
            if (nextMode == Mode.IDLE && mode == Mode.WORK && lastWork == now) {
                idleAfterWork = true;
                return;
            }
            boolean sameOutage = false;
            // An old work callback alone cannot certify intervening ticks.
            if (needsHeartbeat() && heartbeat + 1 < now) {
                sameOutage = activeCount > 0 && mode == nextMode && (mode == Mode.BLOCKED || mode == Mode.PARTIAL);
                append(heartbeat + 1);
                changed = now;
                mode = Mode.UNKNOWN;
                cause = Reason.UNKNOWN;
            }
            heartbeat = now;
            if (mode == nextMode && cause == reason) return;
            touched = clock.now;
            append(now);
            continued = sameOutage;
            if (mode == Mode.BLOCKED || mode == Mode.PARTIAL || nextMode == Mode.BLOCKED || nextMode == Mode.PARTIAL) {
                impact = clock.now;
                indexRevision++;
            }
            mode = nextMode;
            cause = reason;
            changed = now;
            revision++;
            if (mode == Mode.BLOCKED || mode == Mode.PARTIAL) index();
        }
        private void append(long end) {
            if (mode == Mode.UNKNOWN || end <= changed) return;
            if (spans == null) spans = new ArrayDeque<>();
            while (!spans.isEmpty() && (spans.size() >= 1024 || FaultLedger.this.spans >= MAX_SPANS
                    || clock.wall(spans.getFirst().end) <= clock.now - FaultClock.HOUR)) {
                var gone = spans.removeFirst();
                if (clock.wall(gone.end) > clock.now - FaultClock.HOUR) lost++;
                FaultLedger.this.spans--;
            }
            if (FaultLedger.this.spans >= MAX_SPANS) { lost++; return; }
            spans.addLast(new Span(changed, end, mode, cause, continued));
            FaultLedger.this.spans++;
        }
        private boolean needsHeartbeat() {
            return mode == Mode.WORK || mode == Mode.PARTIAL
                    || mode == Mode.BLOCKED && cause != Reason.STRUCTURE && cause != Reason.PARTS;
        }
        long until() { return needsHeartbeat() ? Math.min(heartbeat + 1, clock.tick) : clock.tick; }
        Totals totals(FaultClock.Window window) {
            resolveIdle();
            Totals result = new Totals();
            result.clipped = lost != 0;
            if (spans != null) for (var s : spans) result.add(clock, window, s.start, s.end, s.mode, s.reason, s.continued);
            result.add(clock, window, changed, until(), mode, cause, continued);
            return result;
        }
        Totals ranking(long length) {
            if (cached == null || clock.tick - cachedAt >= 20 || cachedLength != length || cachedRevision != changed) {
                cachedAt = clock.tick;
                cachedRevision = changed;
                cachedLength = length;
                cached = totals(clock.window(length));
            }
            return cached;
        }
        JobRef bind(Object job, UUID id) {
            var ref = disrupted.get(job);
            if (ref != null && ref.host == this && ref.id.equals(id)) return ref;
            if (ref != null) ref.host.retire(ref, End.CHANGED);
            if (full()) return null;
            return new JobRef(this, job, id);
        }
        JobRef binding(Object job) {
            return tasks == 0 ? null : disrupted.get(job);
        }
        Event find(Object task, Object key) {
            if (failures == null) return null;
            var set = failures.get(task);
            if (set == null) return null;
            return key == null ? set.plain : set.outputs == null ? null : set.outputs.get(key);
        }
        void retry(Event e, Reading value) {
            e.retry(clock, value);
            revision++;
        }
        boolean continuing(Object task, Object slot, Phase phase, Reason reason, Reading value, Object preparationKey) {
            var old = find(task, slot);
            if (old == null) return false;
            if (old.phase == phase && old.reason == reason && (phase != Phase.PREPARE
                    || Objects.equals(preparationKey, failures.get(task).preparation))) {
                retry(old, value);
                return true;
            }
            finish(task, slot, End.CHANGED, Reading.NONE);
            return false;
        }
        long suspectedStall() {
            if (weakSince < 0 || heartbeat + 1 < clock.tick) weakSince = clock.tick;
            if (clock.tick - weakSince >= 20) return weakSince;
            transition(Mode.UNKNOWN, Reason.UNKNOWN);
            return -1;
        }
        // An edit that leaves an accepted recipe running is a point in time. It must never replace
        // an outstanding task rejection or participate in the machine downtime index.
        Event note(UUID task, Reason reason, Scene scene, Reading value, End result) {
            if (closed != null && !closed.isEmpty()) {
                var last = closed.getLast();
                if (last.start == clock.tick && last.task.equals(task) && last.reason == reason
                        && last.outcome == result && last.first.equals(value) && last.scene.equals(scene)) return last;
            }
            var e = new Event(++next, task, Phase.CONTROL, reason, clock.tick, clock.now, scene, value);
            e.outcome = result;
            e.until = clock.tick;
            e.endedAt = touched = clock.now;
            store(e);
            revision++;
            return e;
        }
        void begin(UUID task, Object key, Phase phase, Reason reason, Scene scene, Reading value, long since) {
            begin(task, key, phase, reason, scene, value, since, null);
        }
        void begin(Object task, Object key, Phase phase, Reason reason, Scene scene, Reading value, long since, Object preparation) {
            if (full()) return;
            var id = task instanceof JobRef ref ? ref.id : (UUID) task;
            var e = new Event(++next, id, phase, reason, since, clock.wall(since), scene, value);
            e.elapsed = clock.duration(since, clock.tick);
            e.ticks = clock.ticks(since, clock.tick);
            e.observedAt = clock.elapsed();
            e.ticksAt = clock.effective();
            e.last = clock.tick;
            e.lastAt = clock.now;
            touched = clock.now;
            // Bound live material identity and the last/recovery scalar updates as well.
            e.bytes += (key == null && preparation == null ? 1024 : 5632)
                    + (value.required.length() + value.available.length() > 36 ? 2048 : 256);
            while (!archived.isEmpty() && memory + e.bytes > MAX_MEMORY) archived.firstEntry().getValue().discard();
            if (memory + e.bytes > MAX_MEMORY) { loseLive(); return; }
            if (task instanceof JobRef ref) {
                Object job = ref.get();
                if (job == null || ref.host != this) return;
                e.job = ref;
                disrupted.put(job, ref);
            }
            if (failures == null) failures = new HashMap<>();
            var set = failures.computeIfAbsent(task, k -> new Failures());
            if (set.empty() && !task.equals(MACHINE)) tasks++;
            if (key == null) {
                set.plain = e;
                set.preparation = preparation;
            }
            else {
                if (set.outputs == null) set.outputs = new HashMap<>();
                set.outputs.put(key, e);
                e.material = new WeakReference<>(key instanceof Refund r ? r.material : key);
            }
            active++;
            activeCount++;
            memory += e.bytes;
            revision++;
            if (e.fault()) {
                impact = clock.now;
                index();
                if (causes == null) causes = new int[Reason.values().length];
                if (++causes[reason.ordinal()] == 1) uniqueCauses++;
                only = reason;
            }
        }

        void loseLive() {
            missingLive = true;
            if (lost < Integer.MAX_VALUE) lost++;
        }
        boolean full() {
            if (activeCount < MAX_LIVE && active < MAX_ACTIVE) return false;
            loseLive();
            return true;
        }

        void finish(Object task, Object key, End outcome, Reading proof) {
            if (failures == null) return;
            var set = failures.get(task);
            if (set == null) return;
            var e = key == null ? set.plain : set.outputs == null ? null : set.outputs.remove(key);
            if (e == null) return;
            if (key == null) { set.plain = null; set.preparation = null; }
            if (set.empty()) {
                failures.remove(task);
                if (!task.equals(MACHINE)) tasks--;
            }
            close(e, outcome, proof);
        }

        private void close(Event e, End outcome, Reading proof) {
            if (e.job != null && !failures.containsKey(e.job)) disrupted.remove(e.job.get(), e.job);
            touched = clock.now;
            e.close(clock, outcome, proof);
            activeCount--;
            active--;
            memory -= e.bytes;
            if (e.fault() && --causes[e.reason.ordinal()] == 0 && --uniqueCauses == 1) {
                for (var r : Reason.values()) if (causes[r.ordinal()] > 0) { only = r; break; }
            }
            e.bytes = e.scene.bytes() + e.first.bytes() + e.latest.bytes() + proof.bytes() + e.extraBytes() + 288;
            store(e);
            revision++;
        }
        void store(Event e) {
            if (closed == null) closed = new ArrayDeque<>();
            if (closed.size() >= MAX_HISTORY) discard();
            while (!archived.isEmpty() && (archived.size() >= MAX_CLOSED || memory + e.bytes > MAX_MEMORY))
                archived.firstEntry().getValue().discard();
            if (memory + e.bytes > MAX_MEMORY) { lost++; return; }
            closed.addLast(e);
            archived.put(e.id, this);
            memory += e.bytes;
            if (e.fault()) { impact = Math.max(impact, e.endedAt); index(); }
        }
        private void discard() {
            var e = closed.removeFirst();
            memory -= e.bytes;
            archived.remove(e.id);
            if (e.endedAt > clock.now - FaultClock.HOUR) lost++;
        }
        void retire(Object task, End outcome) {
            if (failures == null) return;
            var set = failures.remove(task);
            if (set == null) return;
            if (!task.equals(MACHINE)) tasks--;
            if (set.plain != null) close(set.plain, outcome, Reading.NONE);
            if (set.outputs != null) for (var event : set.outputs.values()) close(event, outcome, Reading.NONE);
        }
        void disconnect(End reason) {
            transition(Mode.UNKNOWN, Reason.UNKNOWN);
            if (failures != null && !failures.isEmpty())
                for (var task : List.copyOf(failures.keySet())) retire(task, reason);
            attached = null;
            missingLive = false;
            ordinaryRecipe = null;
            grid = null;
            charge = balance = floor = threshold = null;
            gridTick = -1;
            weakSince = -1;
            lastWork = lastIV = -1;
        }
        Event newestFault(long since, boolean open) {
            Event newest = null;
            if (open && failures != null) for (var set : failures.values()) {
                if (set.plain != null && set.plain.fault() &&
                        (newest == null || set.plain.id > newest.id)) newest = set.plain;
                if (set.outputs != null) for (var e : set.outputs.values())
                    if (e.fault() && (newest == null || e.id > newest.id)) newest = e;
            }
            if (!open && closed != null) for (var e : closed)
                if (e.fault() && e.endedAt >= since && (newest == null || e.id > newest.id)) newest = e;
            return newest;
        }
        Event incident(long id) {
            if (id <= 0) return null;
            if (closed != null) for (var e : closed) if (e.id == id)
                return e.endedAt >= clock.now - FaultClock.HOUR && e.at <= clock.now ? e : null;
            if (failures != null) for (var set : failures.values()) {
                if (set.plain != null && set.plain.id == id) return set.plain;
                if (set.outputs != null) for (var e : set.outputs.values()) if (e.id == id) return e;
            }
            return null;
        }
        List<Event> events(long from, long to, boolean openOnly) {
            var rows = new ArrayList<Event>();
            if (failures != null) for (var set : failures.values()) {
                if (set.plain != null && set.plain.at <= to) rows.add(set.plain);
                if (set.outputs != null)
                    for (var e : set.outputs.values()) if (e.at <= to) rows.add(e);
            }
            if (!openOnly && closed != null)
                for (var e : closed) if (e.at <= to && e.endedAt >= from) rows.add(e);
            rows.sort(NEWEST);
            return rows;
        }
        Reason root() {
            var machine = find(MACHINE, null);
            if (machine != null && machine.fault()) return machine.reason;
            return uniqueCauses > 1 ? Reason.MULTIPLE : uniqueCauses == 1 ? only : Reason.UNKNOWN;
        }
        void cycle(int total, boolean enabled) {
            lastIV = clock.tick;
            // A refused operation lost to a cap does not prove a normal queue interval.
            // Return to full coverage once all remaining tasks are accounted for.
            if (tasks >= total) missingLive = false;
            if (lastWork == clock.tick)
                transition(tasks == 0 ? Mode.WORK : Mode.PARTIAL, tasks == 0 ? Reason.UNKNOWN : root());
            else if (!enabled) transition(Mode.PAUSED, Reason.DISABLED);
            else if (total > 0 && tasks >= total) transition(Mode.BLOCKED, root());
            else if (total == 0) transition(Mode.IDLE, Reason.UNKNOWN);
            else if (missingLive) transition(Mode.UNKNOWN, Reason.UNKNOWN);
            else transition(Mode.QUEUE, Reason.UNKNOWN);
        }
    }
}
