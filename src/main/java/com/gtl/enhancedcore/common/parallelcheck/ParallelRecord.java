package com.gtl.enhancedcore.common.parallelcheck;

import static com.gtl.enhancedcore.common.parallelcheck.ParallelDecision.*;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.ordertrace.ParallelTrace;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import java.lang.ref.WeakReference;
import java.math.BigInteger;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Mutable, server-thread only. One failed attempt can be reused across unlimited retries. */
final class ParallelRecord {
    final UUID task, rule;
    final WeakReference<IvJob> job;
    final WeakReference<MEPatternBufferPartMachine> buffer;
    final ParallelTrace.Id link;
    final int slot;
    final ResourceLocation recipe, type;
    final Mode mode;
    final Bounds bounds = new Bounds();
    long generation, dispatched = MISSING, multiplier = MISSING, scale = MISSING;
    long batch, at, last, retries, failureAt, seen, total, completed, remaining, cwu = MISSING, totalCwu = MISSING;
    int duration, elapsed, ordinal, threads, rank = -1;
    boolean expanded, interrupted;
    int chamber = -1;
    Stage stage = Stage.QUEUED;
    Reason start, reason = Reason.UNKNOWN, hint, lastFailure;
    Supply supply;
    BigInteger cost, left, required, paid, available, input, bufferEU, balance, floor, resume;
    UUID account;
    WeakReference<AEKey> goal;
    AEKey ordinaryKey; // Untagged registry identity, never a live stack.
    long goalAmount;
    long nominalVoltage = MISSING, powerTick, advancedTick = MISSING, occupancy = MISSING, installed = MISSING;
    long confirmedUnitEUt = MISSING;
    BigInteger machinePaid, opening, startupStock, netDelta;
    long powerAt, conditionNeed = MISSING, conditionHave = MISSING;
    boolean needsResume;
    long rejectedTurn = MISSING, eligibleTurn = MISSING;
    boolean checked, truncated;
    MaterialBound.Memo<AEKey> memo;
    List<MaterialBound<AEKey>> materials = List.of();
    List<Line> lines = List.of();
    record Line(ResourceLocation recipe, ResourceLocation type, long wanted, long actual) {}

    ParallelRecord(IvJob j, MEPatternBufferPartMachine b, Mode mode, int ordinal, long now) {
        task = j.id; rule = j.rule; slot = j.slot;
        this.mode = mode; this.ordinal = ordinal;
        job = new WeakReference<>(j); buffer = new WeakReference<>(b);
        link = ParallelTrace.identity(j);
        recipe = j.recipe.id; type = j.recipe.recipeType.registryName;
        at = last = now; total = j.totalOperations; remaining = j.remaining; completed = j.completedOperations;
        bounds.reset(new Round(), j.remaining, j.completedOperations, link != null);
        if (j.active() || !j.pending.isEmpty()) {
            stage = j.active() ? Stage.RUNNING : Stage.OUTPUT;
            if (j.active()) {
                bounds.actual = j.parallel;
                duration = j.duration; elapsed = j.elapsed;
                cost = j.energyTotal; left = j.energyLeft;
                bounds.reserved = mode == Mode.ISOLATED ? j.parallel : j.nativeCapacity;
            }
            reason = j.active() ? Reason.UNKNOWN : Reason.DELIVERY;
            truncated = true;
        }
    }
    ParallelRecord(GTRecipe r, long now, long actual, int threads, int duration) {
        mode = Mode.ORDINARY;
        task = new UUID(0, ParallelSignals.nextBatch()); slot = -1; link = null; rule = null; buffer = null; job = null;
        recipe = r.id; type = r.recipeType.registryName;
        at = last = now;
        this.threads = threads; this.duration = duration;
        bounds.reset(new Round(), MISSING, MISSING, false);
        bounds.actual = actual;
        stage = Stage.RUNNING;
        start = reason = Reason.ORDINARY;
    }
    boolean live() { return stage != Stage.FINISHED; }
    boolean running() { return stage == Stage.RUNNING || stage == Stage.BLOCKED; }
    void reset(Round round, IvJob j) {
        bounds.reset(round, j.remaining, j.completedOperations, link != null);
        stage = Stage.QUEUED;
        at = last = round.at;
        hint = null; reason = Reason.UNKNOWN;
        cost = left = required = paid = available = input = bufferEU = balance = floor = resume = machinePaid = null;
        installed = nominalVoltage = MISSING;
        supply = null; account = null;
        checked = truncated = needsResume = false;
        conditionNeed = conditionHave = MISSING; powerAt = 0;
        cwu = totalCwu = MISSING;
    }
    void reject(Reason why, long now, long turn) {
        if (stage == Stage.OUTPUT) why = Reason.DELIVERY;
        else stage = running() ? Stage.BLOCKED : Stage.REJECTED;
        if (lastFailure != why) { retries = 0; lastFailure = why; failureAt = now; }
        if (stage == Stage.BLOCKED) { paid = null; interrupted = true; }
        if (why == Reason.OFFLINE) { available = null; balance = null; }
        reason = why;
        if (turn != rejectedTurn || retries == 0) retries++;
        rejectedTurn = turn;
        if (stage == Stage.REJECTED) at = failureAt;
        last = now;
    }
    void commit(IvJob j, long now) {
        bounds.actual = j.parallel;
        bounds.reserved = mode == Mode.ISOLATED ? j.parallel : j.nativeCapacity;
        opening = required; startupStock = bufferEU;
        // DT-3 grants physical shares. Sub-tick copies are operations, not shares.
        start = mode == Mode.FURNACE ? (bounds.completed > 0 && j.remaining == 0 ? Reason.TAIL : Reason.CHAMBER)
                : bounds.direct();
        reason = start; stage = Stage.RUNNING;
        lastFailure = null; retries = 0; at = last = now;
        elapsed = j.elapsed; duration = j.duration; remaining = j.remaining;
        cost = j.energyTotal; left = j.energyLeft;
        if (mode != Mode.ISOLATED && j.supplyPower > 0) nominalVoltage = j.supplyPower;
        required = j.ivGalaxy ? j.ivGalaxyEUt : j.nativeWireless ? j.nativeWirelessEUt : BigInteger.valueOf(j.eut);
        if (supply == null) supply = j.ivGalaxy ? Supply.STELLAR : j.nativeWireless ? Supply.WIRELESS : Supply.LOCAL;
    }
    void progress(IvJob j, BigInteger payment, long tick) {
        advancedTick = tick; lastFailure = null; retries = 0;
        stage = Stage.RUNNING; paid = payment; left = j.energyLeft;
        duration = j.duration; elapsed = j.elapsed;
        reason = advanced(start, required, payment);
        if (totalCwu >= 0 && j.nativeComputation != null) cwu = j.nativeComputation.completed();
    }
    MaterialBound<AEKey> limiting() {
        if (bounds.limit <= 0 || bounds.fit < 0 || bounds.fit >= bounds.limit) return null;
        for (var row : materials) {
            var missing = row.shortage(bounds.fit + 1);
            if (missing != null && missing.signum() > 0) return row;
        }
        return null;
    }
}
