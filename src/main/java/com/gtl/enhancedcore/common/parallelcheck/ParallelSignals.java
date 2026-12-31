package com.gtl.enhancedcore.common.parallelcheck;

import static com.gtl.enhancedcore.common.parallelcheck.ParallelDecision.*;
import appeng.api.stacks.AEKey;
import com.google.common.cache.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.lang.ref.WeakReference;
import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Attached only at decisions made by the existing engines. No scheduling, storage or payment operations. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class ParallelSignals {
    static final int LIVE = 64, HISTORY = 16, PROOFS = 8, WATCHES = 64;
    private static final int STAMPS = 16_384;
    private static final int EXPANDED = ParallelDirectory.MAX_PAGES * ParallelDirectory.ROWS + ParallelDirectory.MAX_TARGETS;
    // Reserve the worst configured shape even for cold hosts. No grid table, world, inventory
    // or recipe graph is owned here. Estimates include map entries, the circular time window,
    // sparse directory, weak handles, 16 needs / 32 supplies per proof and ordinary line lists.
    // The cache pays for each host up front, so mutable records never outgrow a stale LRU weight.
    private static final int HOST_KIB = 48 + (LIVE + EXPANDED + HISTORY + 2) * 3 + PROOFS * 12;
    // Include a full turn of just-evicted subscribers awaiting the end-of-tick sweep.
    private static final int AVAILABLE_KIB = 176 * 1024 - WATCHES * HOST_KIB - STAMPS / 4 - 64;
    private static final int BY_MEMORY = AVAILABLE_KIB / HOST_KIB;
    static final int HOSTS = BY_MEMORY < 256 ? BY_MEMORY : 256;
    private static final Cache<Object, ParallelSignals> HOST = CacheBuilder.newBuilder().weakKeys()
            .maximumSize(HOSTS).concurrencyLevel(1).build();
    // A hot task outside the first 64 still has one real shared commit number, even without a viewer.
    record Stamp(WeakReference<MetaMachine> owner, WeakReference<IvJob> job, long batch, long at) {}
    private static final Cache<UUID, Stamp> overflow = CacheBuilder.newBuilder()
            .maximumSize(STAMPS).concurrencyLevel(1).build();
    private static final ArrayList<ParallelSignals> watching = new ArrayList<>();
    public static final ParallelSignals NONE = new ParallelSignals(null, Mode.NATIVE);
    private static long sequence = ThreadLocalRandom.current().nextLong(1L << 60, 1L << 62);
    private static boolean enabled = true;
    private static int cursor, lastRotation = Integer.MIN_VALUE;
    static long nextBatch() { return ++sequence; }
    List<ParallelRecord.Line> dt3 = List.of();
    static long errors;
    final WeakReference<MetaMachine> host;
    final LinkedHashMap<UUID, ParallelRecord> jobs = new LinkedHashMap<>();
    final ArrayDeque<ParallelRecord> history = new ArrayDeque<>();
    private final ArrayDeque<WeakReference<ParallelRecord>> proofs = new ArrayDeque<>();
    private long nextDetailTurn;
    private ParallelDirectory directory;
    private boolean extraBatches;
    // UUIDs are unique within one buffer, not necessarily between buffers. Allocate only on a real collision.
    private Set<UUID> collisions;
    final Round round = new Round();
    private final LongAllocation.Proof<AEKey> scratch = new LongAllocation.Proof<>();
    Mode mode;
    ParallelRecord lastStart, current, ordinary;
    ParallelWindow window;
    int tick, expires, count, lanes, running, queued, output, ordinal, physicalThreads, smallRuns;
    long perLane = MISSING;
    long pool = MISSING, used, actual, now, revision, advancedTick = MISSING, turn;
    long firstDemand, selectedRound, failedCallback = MISSING;
    BigInteger wideUsed, wideActual;
    boolean partial, paused;
    Reason primary = Reason.IDLE;
    private Reason pending, productive;
    private long most;
    private int positives;
    private int publishedAt = Integer.MIN_VALUE;
    private UUID gridAccount;
    private BigInteger lastBalance, lastFloor, lastResume, localSpent;
    private boolean needsResume;

    private ParallelSignals(MetaMachine m, Mode mode) {
        host = new WeakReference<>(m); this.mode = mode;
    }
    static ParallelSignals find(Object m) { return m == null || !enabled ? null : HOST.getIfPresent(m); }
    static ParallelSignals state(MetaMachine m, Mode mode) { return state(m, mode, false); }
    static ParallelSignals forView(MetaMachine m) {
        var s = find(m);
        return s != null ? s : state(m, Mode.ORDINARY, true);
    }
    private static ParallelSignals state(MetaMachine m, Mode mode, boolean requested) {
        if (!enabled || m == null || !(m.getLevel() instanceof ServerLevel level)) return NONE;
        var s = find(m);
        if (s == null) {
            // More than HOSTS working controllers must not cause every cache entry to be rebuilt every tick.
            // A real viewer takes priority. In the background rotate at most one saturated slot per second.
            if (!requested && HOST.size() >= HOSTS) {
                int t = level.getServer().getTickCount();
                if (t >= lastRotation && (long)t - lastRotation < 20) return NONE;
                lastRotation = t;
            }
            s = new ParallelSignals(m, mode);
            HOST.put(m, s);
        }
        s.tick = level.getServer().getTickCount();
        s.now = System.currentTimeMillis();
        if (s.mode != mode && (s.mode == Mode.ORDINARY || mode == Mode.ORDINARY)) {
            s.ordinary = null; s.dt3 = List.of(); s.current = null;
            s.count = s.running = s.queued = s.output = 0;
            s.wideActual = s.wideUsed = null; s.actual = s.used = 0;
            s.pool = MISSING;
        }
        s.mode = mode;
        return s;
    }
    public static ParallelSignals begin(MetaMachine m, boolean nativeEngine, boolean furnaces, boolean chemical, boolean empty) {
        try {
            if (!enabled || empty && find(m) == null) return NONE;
            var s = state(m, furnaces ? Mode.FURNACE : chemical ? Mode.CHEMICAL : nativeEngine ? Mode.NATIVE : Mode.ISOLATED);
            if (s == NONE) return s;
            s.turn++;
            s.round.wideOccupied = null;
            if (s.directory != null && !s.directory.begin(s.tick, s.turn, s.running, s.queued)) s.directory = null;
            s.selectedRound = 0;
            return s;
        } catch (RuntimeException ex) { errors++; return NONE; }
    }
    public static void accepted(MetaMachine m, MEPatternBufferPartMachine b, IvJob j, long sent, long multiplier, long scale) {
        try {
            if (!enabled) return;
            var existing = find(m);
            var s = state(m, existing == null ? Mode.NATIVE : existing.mode);
            if (s == NONE) return;
            var r = s.ensure(b, j);
            if (r == null) return;
            r.dispatched = sent > 0 ? sent : MISSING; r.multiplier = multiplier; r.scale = scale;
            var goal = com.gtl.enhancedcore.common.ordertrace.ParallelTrace.acceptingGoal(j);
            if (goal != null) { r.goal = new WeakReference<>(goal.what()); r.goalAmount = goal.amount(); }
        } catch (RuntimeException ex) { errors++; }
    }
    ParallelDirectory directory() {
        if (directory == null) directory = new ParallelDirectory();
        return directory;
    }
    Stamp stamp(UUID id) {
        if (!extraBatches || id == null || withheld(id)) return null;
        var value = overflow.getIfPresent(id);
        return value != null && value.owner == host && value.job.get() != null ? value : null;
    }
    private void forgetStamp(UUID id) {
        if (!extraBatches) return;
        var saved = overflow.getIfPresent(id);
        if (saved != null && saved.owner == host) overflow.invalidate(id);
    }
    private boolean occupies(IvJob j) {
        return j.active() && (!j.halted || mode == Mode.FURNACE || mode == Mode.ISOLATED);
    }
    private ParallelRecord entry(IvJob j) {
        var row = jobs.get(j.id);
        return row != null && row.job.get() == j ? row : null;
    }
    private boolean withheld(UUID id) {
        return collisions != null && (collisions.contains(id) || collisions.size() >= LIVE && !jobs.containsKey(id));
    }
    private void conflict(UUID id) {
        if (collisions == null) collisions = new HashSet<>();
        if (collisions.size() < LIVE) collisions.add(id);
        jobs.remove(id);
        forgetStamp(id);
        if (lastStart != null && id.equals(lastStart.task)) lastStart = null;
        if (current != null && id.equals(current.task)) current = null;
        history.removeIf(row -> id.equals(row.task));
        partial = true;
    }
    private ParallelRecord ensure(MEPatternBufferPartMachine b, IvJob j) { return ensure(b, j, false); }
    private ParallelRecord ensure(MEPatternBufferPartMachine b, IvJob j, boolean requested) {
        if (this == NONE || withheld(j.id)) return null;
        var r = jobs.get(j.id);
        boolean same = r != null && r.job.get() == j && r.buffer.get() == b;
        if (same && r.live() && r.mode == mode) return r;
        // A replacement from an earlier round can be observed anew. Two distinct owners in this
        // very traversal must never share payment, stock, fault or batch evidence.
        if (r != null && !same && turn != 0 && r.seen == turn) { conflict(j.id); return null; }
        if (r == null && jobs.size() >= (requested ? LIVE + EXPANDED : LIVE)) { partial = true; return null; }
        var prior = r == null && extraBatches ? stamp(j.id) : null;
        if (prior != null && prior.job.get() != j) { conflict(j.id); return null; }
        var next = new ParallelRecord(j, b, mode, r == null ? ++ordinal : r.ordinal, now);
        if (same) {
            next.scale = r.scale; next.multiplier = r.multiplier; next.dispatched = r.dispatched;
            next.generation = r.generation;
            next.goal = r.goal; next.goalAmount = r.goalAmount;
        } else if (b.getGrid() != null) next.generation = MaterialTraceAccess.generation(b.getGrid());
        next.expanded = r != null ? r.expanded : jobs.size() >= LIVE;
        if (next.running() || next.stage == Stage.OUTPUT) {
            var stored = r == null ? prior : stamp(j.id);
            if (stored != null && stored.job.get() == j) { next.batch = stored.batch; next.at = stored.at; }
        }
        jobs.put(j.id, next);
        return next;
    }
    public void track(MEPatternBufferPartMachine b, IvJob j) {
        try {
            int rank = directory == null ? -1 : directory.visit(j.id, occupies(j), !j.pending.isEmpty(), tick);
            var r = ensure(b, j, rank >= 0);
            if (r == null) return;
            if (r.expanded && rank < 0) {
                if (jobs.size() > LIVE) { jobs.remove(j.id); partial = true; return; }
                r.expanded = false;
            }
            r.rank = directory == null ? -1 : rank >= 0 ? rank : ~rank;
            r.seen = turn;
            if (j.cancelled) { r.reason = Reason.CANCELLED; r.stage = Stage.FINISHED; }
            else if (j.halted) r.reject(Reason.HALTED, now, turn);
        } catch (RuntimeException ex) { errors++; }
    }
    public long occupied(long current, long increment) {
        if (this != NONE) round.wideOccupied = plus(round.wideOccupied, current, increment);
        return saturating(current, increment);
    }
    public void limits(long pool, int threads, long remaining, int slots, long used) {
        if (this == NONE) return;
        this.pool = pool; lanes = threads;
        round.reset(turn, now, pool, remaining, threads, slots, used);
        selectedRound = turn;
    }
    public void candidate(IvJob j) {
        var r = entry(j);
        if (r == null || r.running() || r.stage == Stage.OUTPUT || r.stage == Stage.FINISHED) return;
        if (r.bounds.number != turn) {
            r.reset(round, j);
            r.materials = List.of();
        }
        r.hint = Reason.ROTATION;
    }
    public boolean filter(IvJob j, boolean excluded, boolean passive) {
        if (excluded) {
            var r = entry(j);
            if (r != null) r.reject(passive ? Reason.PASSIVE : Reason.CONDITION, now, turn);
        }
        return excluded;
    }
    public void capacity(IvJob j, long cap, boolean precision) {
        var r = entry(j);
        if (r != null) { r.bounds.cap = cap; r.bounds.precision = precision; }
    }
    public LongAllocation.Proof<AEKey> matching(IvJob j, long limit, boolean free) {
        var r = entry(j);
        if (r == null) return null;
        r.stage = Stage.SELECTED; r.hint = null;
        r.bounds.freePath = free;
        r.bounds.limit = limit;
        if (limit <= 0) return null;
        scratch.clear();
        return scratch;
    }
    public void matched(IvJob j, long fit, boolean free) {
        if (this == NONE) return;
        var r = entry(j);
        if (r == null) { round.candidate(null, free ? 0 : fit); return; }
        var b = r.bounds;
        round.candidate(r.link == null ? null : r.link.order(), b.freePath ? 0 : fit);
        b.fit = fit; r.stage = Stage.MATCHED;
        if (b.limit <= 0) return;
        try {
            b.overlaps = scratch.overlaps();
            if (fit < b.limit || watchingDetails()) {
                if (scratch.partial()) { r.truncated = true; return; }
                if (scratch.size() == 0) return;
                if (r.memo == null) {
                    if (proofs.size() >= PROOFS) {
                        // Avoid a perpetual eviction loop when many unchanged, ineligible jobs retry.
                        if (fit == 0 && turn < nextDetailTurn) { r.truncated = true; return; }
                        if (fit == 0) nextDetailTurn = turn + 20;
                        var previous = proofs.removeFirst().get();
                        if (previous != null) {
                            if (!previous.materials.isEmpty()) previous.truncated = true;
                            previous.memo = null;
                            previous.materials = List.of();
                        }
                    }
                    proofs.addLast(new WeakReference<>(r));
                }
                if (r.memo == null || !r.memo.matches(scratch)) r.memo = new MaterialBound.Memo<>(scratch);
                r.materials = r.memo.rows();
            }
        } catch (RuntimeException ex) { errors++; }
        finally { scratch.clear(); }
    }
    public void allocation(IvJob j, long want, long grant, long free) {
        var r = entry(j);
        if (r == null) return;
        if (r.bounds.freePath) {
            r.bounds.grant = free;
        } else r.bounds.allocated(round, want, grant);
        if (r.stage == Stage.REJECTED) return;
        r.stage = Stage.GRANTED;
        if (grant == 0 && free == 0) r.reject(want > 0 ? Reason.ROTATION :
                r.bounds.limit == 0 ? Reason.CAPACITY : Reason.MATERIAL, now, turn);
    }
    public void furnace(IvJob j, int lane, long offered) {
        candidate(j);
        var r = entry(j);
        if (r == null) return;
        r.hint = null; r.chamber = lane; r.bounds.cap = offered;
        r.stage = Stage.GRANTED;
    }
    public void preparing(IvJob j) {
        var r = entry(j);
        if (r != null) { r.stage = Stage.PREPARING; r.hint = null; }
    }
    public void modified(IvJob j, long parallel, long shares) {
        var r = entry(j);
        if (r == null) return;
        r.bounds.modified = parallel; r.bounds.shares = shares;
        if (mode == Mode.FURNACE) r.bounds.grant = shares;
    }
    public void clipped(IvJob j, boolean time) {
        var r = entry(j);
        if (r != null) r.bounds.clipped = time ? Reason.TIME_LIMIT : Reason.POWER_LIMIT;
    }
    public void research(IvJob j, long total) {
        var r = entry(j);
        if (r != null) r.totalCwu = total;
    }
    public void paidInputs(IvJob j) {
        if (this == NONE || withheld(j.id)) return;
        var r = entry(j);
        if (r == null) {
            var prior = stamp(j.id);
            if (jobs.containsKey(j.id) || prior != null && prior.job.get() != j) { conflict(j.id); return; }
        }
        long number = nextBatch();
        if (r != null) r.batch = number;
        if (r == null || r.expanded) {
            try {
                extraBatches = true;
                overflow.put(j.id, new Stamp(host, new WeakReference<>(j), number, now));
            } catch (RuntimeException ex) { errors++; }
        }
    }
    public void started(IvJob j) {
        var r = entry(j);
        if (r == null) return;
        r.commit(j, now);
        if (r.link != null && r.bounds.completed == 0) {
            try { com.gtl.enhancedcore.common.ordertrace.FaultTargets.track(j); }
            catch (RuntimeException ex) { errors++; }
        }
        smallRuns = r.reason != Reason.DISPATCH || !watchingDetails() ? 0 :
                lastStart != null && lastStart.buffer != null && lastStart.generation == r.generation && lastStart.slot == r.slot
                && lastStart.recipe.equals(r.recipe) && lastStart.type.equals(r.type)
                && Objects.equals(lastStart.buffer.get(), r.buffer.get()) && lastStart.bounds.before == r.bounds.before
                ? Math.min(10_000, smallRuns + 1) : 1;
        lastStart = r;
        revision++;
    }
    public void rejected(IvJob j, String key) {
        var r = entry(j);
        if (r == null) return;
        if (!r.running() && r.stage != Stage.OUTPUT && selectedRound == turn && r.bounds.number != turn)
            candidate(j);
        Reason cause = refused(key);
        if (cause == Reason.CAPACITY && !r.running()) {
            if (round.slots <= 0) cause = Reason.THREADS;
            else if (round.free > 0) cause = Reason.ROTATION;
        }
        if (cause == Reason.MATERIAL && r.bounds.overlaps) cause = Reason.JOINT;
        if (r.hint != null && r.hint != Reason.ROTATION && cause != Reason.HALTED) cause = r.hint;
        r.hint = null;
        r.conditionNeed = r.conditionHave = MISSING;
        if ((cause == Reason.CONDITION || cause == Reason.VOLTAGE || cause == Reason.MODIFIER || cause == Reason.TEMPERATURE)
                && j.waitingDetail != null && j.waitingDetail.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents detail) {
            switch (detail.getKey()) {
                case "gtl_enhancedcore.diagnostic.iv_native_research_hatch",
                        "gtl_enhancedcore.diagnostic.iv_native_research_missing" -> cause = Reason.RESEARCH;
                case "gtl_enhancedcore.diagnostic.iv_native_temperature", "gtl_enhancedcore.diagnostic.iv_native_voltage" -> {
                    if (detail.getArgs().length == 2 && detail.getArgs()[0] instanceof Number need && detail.getArgs()[1] instanceof Number have) {
                        r.conditionNeed = need.longValue(); r.conditionHave = have.longValue();
                        cause = detail.getKey().endsWith("_temperature") ? Reason.TEMPERATURE : Reason.VOLTAGE;
                    }
                }
            }
        }
        r.reject(cause, now, turn);
    }
    public void special(IvJob j, String why) {
        var r = entry(j);
        if (r == null) return;
        r.hint = switch (why) {
            case "reserve" -> Reason.RESERVE;
            case "offline" -> Reason.OFFLINE;
            case "compute" -> Reason.COMPUTATION;
            case "modifier" -> Reason.MODIFIER;
            case "start" -> Reason.REJECTED;
            default -> null;
        };
    }
    public void supply(IvJob j, BigInteger need, BigInteger available, long rate, long stored, String path) {
        var r = entry(j);
        if (r == null) return;
        r.supply = switch (path) {
            case "grid" -> Supply.GRID;
            case "wireless" -> Supply.WIRELESS;
            case "stellar" -> Supply.STELLAR;
            case "furnace" -> Supply.FURNACE;
            default -> Supply.LOCAL;
        };
        r.required = need; r.available = available;
        if (rate < 0) r.input = null;
        if (stored < 0) r.bufferEU = null;
        r.paid = null; r.checked = true; r.powerTick = tick; r.powerAt = now;
        if (rate >= 0 && (r.input == null || r.input.longValue() != rate)) r.input = BigInteger.valueOf(rate);
        if (stored >= 0 && (r.bufferEU == null || r.bufferEU.longValue() != stored)) r.bufferEU = BigInteger.valueOf(stored);
    }
    public void sharedPower(IvJob j, long installed, BigInteger paid) {
        var r = entry(j);
        if (r == null) return;
        r.installed = installed;
        r.machinePaid = paid;
    }
    public void guard(IvJob j) {
        var r = entry(j);
        if (r == null) return;
        if (gridAccount == null) {
            r.balance = r.floor = r.resume = null; r.account = null;
            return;
        }
        r.balance = lastBalance; r.floor = lastFloor; r.resume = lastResume; r.account = gridAccount;
        r.needsResume = needsResume;
        gridAccount = null;
    }
    public static void checked(MetaMachine machine, UUID account, BigInteger balance, BigInteger floor, BigInteger resume, boolean waitingForRecovery) {
        try {
            var s = find(machine);
            if (s != null) { s.gridAccount = account; s.lastBalance = balance; s.lastFloor = floor; s.lastResume = resume; s.needsResume = waitingForRecovery; }
        } catch (RuntimeException ex) { errors++; }
    }
    public void beforeGuard() { gridAccount = null; }
    public void eligible(IvJob j) {
        var r = entry(j);
        if (r != null) r.eligibleTurn = turn;
    }
    public void workingDenied() {
        if (this != NONE) failedCallback = turn;
    }
    public void advanced(IvJob j, BigInteger payment) {
        if (this == NONE) return;
        advancedTick = tick;
        var r = entry(j);
        if (r != null) r.progress(j, payment, tick);
    }
    public void complete(IvJob j) {
        var r = entry(j);
        if (r == null) return;
        r.stage = Stage.OUTPUT; r.reason = Reason.DELIVERY;
        r.completed = j.completedOperations; r.last = now;
        revision++;
    }
    void archive(ParallelRecord r) {
        r.stage = Stage.FINISHED;
        r.reason = r.start == null ? Reason.UNKNOWN : r.start;
        if (r.batch == 0) return;
        if (history.size() == HISTORY) history.removeFirst();
        history.addLast(r);
    }
    public void delivered(IvJob j) {
        forgetStamp(j.id);
        var r = entry(j);
        if (r == null) return;
        if (r.live()) archive(r);
        if (j.remaining > 0) {
            try {
                var next = ensure(r.buffer.get(), j);
                if (next != null) next.seen = turn;
            } catch (RuntimeException ex) { errors++; }
        }
    }
    public void retired(IvJob j) {
        forgetStamp(j.id);
        if (collisions != null && collisions.remove(j.id) && collisions.isEmpty()) collisions = null;
        var r = entry(j);
        if (r != null) {
            jobs.remove(j.id);
            if (r.live()) archive(r);
        }
    }
    public void publishing(int size, boolean enabled, BigInteger local) {
        if (this == NONE) return;
        localSpent = local;
        count = size; paused = !enabled;
        used = actual = most = 0;
        wideUsed = wideActual = null;
        running = queued = output = positives = 0;
        pending = productive = null; current = null;
        if (jobs.size() > size || partial && (turn & 15) == 0) jobs.values().removeIf(r -> r.seen != turn);
        if (size == 0) collisions = null;
        partial = size > jobs.size() || collisions != null;
    }
    /** Called inside the host's existing publication loop, including rows beyond its first six. */
    public void publish(IvJob j, long reserved) {
        if (this == NONE) return;
        var r = entry(j);
        boolean occupies = occupies(j);
        if (occupies) {
            running++;
            wideUsed = plus(wideUsed, used, reserved);
            wideActual = plus(wideActual, actual, j.parallel);
            used = saturating(used, reserved);
            actual = saturating(actual, j.parallel);
        } else if (!j.pending.isEmpty()) output++;
        else queued++;
        if (r == null) return;
        r.occupancy = occupies ? reserved : 0;
        // One failed onWorking() aborts only the selected set. Reuse this pass instead of rescanning jobs.
        if (failedCallback == turn && r.eligibleTurn == turn) {
            r.reject(Reason.CONDITION, now, turn);
            var m = host.get();
            var b = r.buffer.get();
            if (m != null && b != null) ParallelEvents.waiting(m, j, "gtl_enhancedcore.diagnostic.conditions", null, b);
        }
        if (localSpent != null && r.powerTick == tick && r.supply != Supply.WIRELESS && r.supply != Supply.STELLAR)
            r.machinePaid = localSpent;
        if (r.stage == Stage.QUEUED && r.hint == Reason.ROTATION) r.reject(Reason.ROTATION, now, turn);
        if (r.stage == Stage.PREPARING) r.reject(Reason.REJECTED, now, turn);
        if (r.stage == Stage.QUEUED && mode == Mode.FURNACE && !paused) r.reject(Reason.FURNACE, now, turn);
        if (r.advancedTick == tick) {
            if (r.bounds.actual > most) { most = r.bounds.actual; current = r; }
            var actualReason = r.stage == Stage.OUTPUT && r.start != null ? r.start : r.reason;
            if (positives++ == 0) productive = actualReason;
            else if (productive != actualReason) productive = Reason.UNKNOWN;
        } else if (current == null || !current.running() && r.running()) current = r;
        if (r.stage == Stage.REJECTED || r.stage == Stage.BLOCKED || r.stage == Stage.OUTPUT) {
            if (pending == null || pending.expected() && !r.reason.expected()) pending = r.reason;
            else if (pending != r.reason && pending.expected() == r.reason.expected()) pending = Reason.UNKNOWN;
        }
    }
    public static long saturating(long a, long b) { return b > Long.MAX_VALUE - a ? Long.MAX_VALUE : a + b; }
    public void published(long perLane, int threads) {
        if (this == NONE) return;
        publishedAt = tick;
        physicalThreads = threads; this.perLane = perLane;
        if (selectedRound != turn) { lanes = threads; pool = MISSING; }
        primary = paused ? Reason.PAUSED : count == 0 ? Reason.IDLE :
                productive != null ? productive : pending != null ? pending : Reason.UNKNOWN;
        if (!paused && queued > 0 && (pending == Reason.THREADS && running >= lanes
                || pending == Reason.CAPACITY && pool > 0 && used >= pool)) primary = pending;
        if (primary == Reason.UNKNOWN && used == pool && used > 0 && positives > 0) primary = Reason.FULL;
        if (partial && primary != Reason.FULL) primary = Reason.UNKNOWN;
        if (primary.demand() && firstDemand == 0) firstDemand = tick;
        if (!primary.demand()) firstDemand = 0;
    }

    boolean watchingDetails() { return expires >= tick && expires > 0; }
    static void subscribe(MetaMachine m, boolean meter) {
        subscribe(m, meter, null);
    }
    static void subscribe(MetaMachine m, boolean meter, String meterState) {
        var s = forView(m);
        if (s == NONE || !(m.getLevel() instanceof ServerLevel level)) return;
        int t = level.getServer().getTickCount();
        if (!watching.contains(s)) {
            if (watching.size() >= WATCHES) return;
            watching.add(s);
        }
        s.expires = Math.max(s.expires, t + (meter ? 2 : 32));
        if (s.window == null || t - s.window.lastTick() > ParallelWindow.WIDTH) s.window = new ParallelWindow();
        if (meter) s.sample(t, meterState);
    }
    private void sample(int t, String meterState) {
        if (window.lastTick() == t && t != 0) return;
        Reason state = primary;
        if (mode == Mode.ORDINARY) state = OrdinaryParallel.sample(this, t);
        boolean fresh = mode == Mode.ORDINARY || publishedAt == t || count == 0 && jobs.isEmpty();
        boolean working = meterState == null ? advancedTick == t : "working".equals(meterState);
        window.add(t, System.nanoTime(), ParallelWindow.classify(state, fresh, meterState), working);
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void end(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || watching.isEmpty() && ParallelQueries.empty()) return;
        int t = e.getServer().getTickCount();
        long stop = System.nanoTime() + 300_000;
        // Alternate priority when several players are looking at busy machines. A full observation
        // budget may defer a page, but must never starve it or allow it to monopolise all samples.
        boolean pagesFirst = watching.size() > 1 && !ParallelQueries.empty() && (t & 1) == 0;
        if (pagesFirst) {
            ParallelQueries.run(stop);
            if (System.nanoTime() >= stop) return;
        }
        for (int left = watching.size(); left > 0 && !watching.isEmpty(); left--) {
            if (cursor >= watching.size()) cursor = 0;
            var s = watching.get(cursor);
            var m = s.host.get();
            if (t > s.expires || m == null || find(m) != s || m.getHolder().getSelf().isRemoved()) {
                watching.remove(cursor);
                s.smallRuns = 0;
            } else {
                cursor++;
                try {
                    // Both handlers run at LOWEST. Before the meter its pending sample takes
                    // priority. After the meter the tick stamp prevents counting it again.
                    if (!com.gtl.enhancedcore.common.production.ProductionMeter.watching(m)) s.sample(t, null);
                } catch (RuntimeException ex) { errors++; }
            }
            if (System.nanoTime() >= stop) break;
        }
        if (!pagesFirst && !ParallelQueries.empty() && System.nanoTime() < stop) ParallelQueries.run(stop);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent e) { watching.clear(); ParallelQueries.clear(); HOST.invalidateAll(); overflow.invalidateAll(); lastRotation = Integer.MIN_VALUE; }
}
