package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultLedger.*;
import com.gtl.enhancedcore.common.faulthistory.FaultLedger.Device;
import static com.gtl.enhancedcore.common.faulthistory.FaultRuntime.*;

import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.item.IGTTool;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gtl.enhancedcore.common.parallelcheck.FaultShortage;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.math.BigInteger;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import org.gtlcore.gtlcore.api.machine.trait.IRecipeStatus;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;

/**
 * Observer only. Each entry is isolated from the machine transaction, including third party
 * code reached through a diagnostic. Do not retry a transfer, charge or recipe here.
 */
public final class FaultSignals {
    private FaultSignals() {}

    public static void meter(Object machine) {
        meter(machine, null);
    }
    public static void meter(Object machine, String state) {
        try { FaultPeers.observe(machine, state); }
        catch (RuntimeException ex) { failures++; }
    }
    public static void reserve(MetaMachine m, BigInteger cost, BigInteger balance, BigInteger floor,
                               BigInteger resume, boolean settlement) {
        try {
            var d = get(m, true);
            if (d == null) return;
            d.gridTick = book.clock.tick;
            d.gridSettlement = settlement;
            if (cost.equals(d.charge) && balance.equals(d.balance) && floor.equals(d.floor) && resume.equals(d.threshold)) return;
            d.gridReason = gridDenial(cost, balance, floor);
            d.charge = cost;
            d.balance = balance;
            d.floor = floor;
            d.threshold = resume;
            d.grid = new Reading(FaultFacts.text(cost), FaultFacts.text(balance),
                    FaultFacts.text(floor), FaultFacts.text(resume), "EU", -1, -1, -1, Double.NaN);
        } catch (RuntimeException ex) { failures++; }
    }

    private static void record(Device d, MetaMachine m, IvJob j, RecipeLogic logic, AEKey key,
                               Phase phase, Reason cause, Reading value, MEPatternBufferPartMachine buffer, long since) {
        record(d, m, j, logic, key, phase, cause, value, buffer, since, null);
    }
    private static void record(Device d, MetaMachine m, IvJob j, RecipeLogic logic, AEKey key,
                               Phase phase, Reason cause, Reading value, MEPatternBufferPartMachine buffer, long since,
                               GTRecipe attempted) {
        Object task = j == null ? MACHINE : d.bind(j, j.id);
        if (task == null) return;
        Object slot = phase == Phase.CONTROL ? phase : phase == Phase.PREPARE ? null :
                phase == Phase.REFUND && key != null ? new Refund(key) : key;
        var account = balanceOwner(m, cause);
        var prior = d.find(task, slot);
        if (prior != null && !java.util.Objects.equals(account, prior.balanceOwner))
            d.finish(task, slot, End.CHANGED, Reading.NONE);
        if (d.continuing(task, slot, phase, cause, value, key)) return;
        if (d.full()) return;
        if (key != null && !FaultFacts.bounded(key)) { d.loseLive(); return; }
        var scene = FaultFacts.capture(m, j, logic, key, buffer, attempted, phase);
        d.begin(task, slot, phase, cause, scene, value, since, phase == Phase.PREPARE ? key : null);
        var event = d.find(task, slot);
        if (event != null) {
            if (key != null && slot == null) event.material = new java.lang.ref.WeakReference<>(key);
            if (buffer != null) event.source = new java.lang.ref.WeakReference<>(buffer);
            if (j != null && key != null && phase != Phase.PREPARE) {
                long product = j.pendingProduct(key);
                if (phase == Phase.REFUND) event.role = Role.REFUND;
                else if (product == 0) event.role = Role.LEFTOVER;
                else if (product < value.remaining()) event.role = Role.MIXED;
                else {
                    var main = com.gtl.enhancedcore.common.ordertrace.ParallelTrace.product(j);
                    if (main != null) event.role = key.equals(main) ? Role.PRODUCT : Role.SECONDARY;
                }
                if (phase != Phase.REFUND && scene.link() != null)
                    event.received = FaultFacts.text(com.gtl.enhancedcore.common.ordertrace.FaultTargets.returned(j, key));
            }
            event.balanceOwner = account;
            event.paymentKnown = value == d.grid && (cause == Reason.GRID_RESERVE
                    || cause == Reason.GRID_RESUME || cause == Reason.GRID_LOW);
            event.settlement = event.paymentKnown && d.gridSettlement;
            if (j != null && scene.link() != null) com.gtl.enhancedcore.common.ordertrace.FaultTargets.track(j);
        }
        d.touched = book.clock.now;
    }

    private static UUID balanceOwner(MetaMachine m, Reason cause) {
        return switch (cause) {
            case GRID_LOW, GRID_RESERVE, GRID_RESUME, GRID_SHARED, GRID_PAYMENT ->
                    com.gtl.enhancedcore.common.grid.FaultGrid.account(m);
            default -> null;
        };
    }

    public static void waiting(MetaMachine m, IvJob job, String reason, Component detail,
                               MEPatternBufferPartMachine buffer) {
        try {
            // The engines also emit "output" for a pending suffix, during cooldown and after
            // partial success. Only a concrete transfer result may open a keyed storage incident.
            if (!enabled || job.cancelled || reason.equals("gtl_enhancedcore.diagnostic.output")) return;
            var d = get(m, true);
            if (d == null) return;
            if (reason.equals("gtl_enhancedcore.diagnostic.iv_parallel") || reason.equals("gtl_enhancedcore.diagnostic.iv_threads")) {
                // An observed queue transition is not proof of a successful payment or an extra failure.
                var prior = d.find(d.binding(job), null);
                if (prior != null && prior.phase != Phase.RETURN) d.finish(d.binding(job), null, End.CHANGED, Reading.NONE);
                return;
            }
            var translated = FaultFacts.detail(detail);
            var cause = FaultFacts.cause(reason, translated);
            var phase = !job.pending.isEmpty() ? Phase.RETURN : job.active() ? Phase.RUN : Phase.PREPARE;
            if (cause == Reason.INGREDIENT && phase == Phase.PREPARE) {
                Object marker = FaultShortage.marker(m, job);
                var old = d.find(d.binding(job), null);
                if (marker != null && old != null && old.admission != null && old.admission.get() == marker) {
                    d.retry(old, null);
                    return;
                }
                var proof = FaultShortage.get(m, job);
                if (proof != null) {
                    var key = proof.material();
                    boolean fluid = key instanceof AEFluidKey;
                    if (!proof.fixed()) cause = fluid ? Reason.FLUID : Reason.INGREDIENT;
                    else if (IvBuffers.isCircuit(key)) cause = Reason.CIRCUIT;
                    else if (key instanceof AEItemKey item && item.getItem() instanceof IGTTool) cause = Reason.TOOL;
                    else cause = Reason.CATALYST;
                    record(d, m, job, null, key, phase, cause, Reading.amount(FaultFacts.text(proof.required()),
                            FaultFacts.text(proof.available()), key == null ? "" : fluid ? "mB" : "item"), buffer, book.clock.tick);
                    var admitted = d.find(d.binding(job), null);
                    if (admitted != null && marker != null) admitted.admission = new java.lang.ref.WeakReference<>(marker);
                    return;
                }
            }
            if (cause == Reason.ME_OFFLINE && buffer != null && buffer.getGrid() != null)
                cause = routeFailure(buffer, job);
            Reading reading;
            if (reason.equals("gtl_enhancedcore.diagnostic.power") && d.gridTick == book.clock.tick) {
                cause = d.gridReason;
                reading = d.grid;
                d.gridTick = -1;
            } else {
                if (reason.equals("gtl_enhancedcore.diagnostic.power") || reason.equals("gtl_enhancedcore.diagnostic.conditions"))
                    cause = switch (FaultShortage.evidence(m, job)) {
                        case OFFLINE -> Reason.GRID_OFFLINE;
                        case COMPUTATION -> Reason.COMPUTATION;
                        case LOCAL_SHARED -> Reason.LOCAL_SHARED;
                        case GRID_SHARED -> Reason.GRID_SHARED;
                        case GRID_LOW -> Reason.GRID_LOW;
                        case GRID_PAYMENT -> Reason.GRID_PAYMENT;
                        case NONE -> cause;
                    };
                var prior = d.find(d.binding(job), null);
                reading = FaultFacts.read(translated, cause, prior == null ? null : prior.latest);
            }
            record(d, m, job, null, null, phase, cause, reading, buffer, book.clock.tick);
        } catch (RuntimeException ex) { failures++; }
    }

    public static void started(MetaMachine m, IvJob job) {
        try {
            var d = get(m, true);
            if (d == null) return;
            var e = d.find(d.binding(job), null);
            if (e != null && e.phase == Phase.PREPARE) d.finish(d.binding(job), null, End.RECOVERED, Reading.NONE);
        } catch (RuntimeException ex) { failures++; }
    }
    public static void advanced(MetaMachine m, IvJob job) {
        try {
            var d = get(m, true);
            if (d == null) return;
            d.lastWork = book.clock.tick;
            if (d.tasks > 0) d.finish(d.binding(job), null, End.RECOVERED, Reading.NONE);
        } catch (RuntimeException ex) { failures++; }
    }
    public static void cycle(MetaMachine m, int jobs, boolean workingEnabled) {
        try {
            var d = get(m, true);
            if (d == null) return;
            control(d, m, workingEnabled);
            d.cycle(jobs, workingEnabled);
            d.gridTick = -1;
        } catch (RuntimeException ex) { failures++; }
    }
    public static void retired(MetaMachine m, IvJob job) {
        try {
            var d = get(m, false);
            if (d != null) d.retire(d.binding(job), job.cancelled ? End.CANCELLED : End.REMOVED);
        } catch (RuntimeException ex) { failures++; }
    }

    public static void transfer(MetaMachine machine, IvJob job, AEKey key, IvOutputTransfer.Result result,
                                MEPatternBufferPartMachine buffer) {
        try {
            if (!enabled || job.cancelled) return;
            var d = get(machine, true);
            if (d == null) return;
            var offline = d.find(d.binding(job), null);
            if (offline != null && offline.phase == Phase.RETURN) {
                d.finish(d.binding(job), null, result.inserted() > 0 ? End.RECOVERED : End.CHANGED, Reading.NONE);
            }
            var old = d.find(d.binding(job), key);
            if (result.inserted() > 0) {
                if (old != null) d.finish(d.binding(job), key, result.remaining() > 0 ? End.ACCEPTING : End.RECOVERED,
                        output(key, result.inserted(), result.remaining(), -1, Double.NaN));
                return;
            }
            var cause = switch (result.state()) {
                case POWER -> Reason.ME_POWER;
                case STORAGE -> Reason.ME_STORAGE;
                case REQUEST_LIMIT -> Reason.ME_LIMIT;
                case REJECTED -> Reason.ME_REJECTED;
                case COMPLETE, PROGRESS -> null;
            };
            if (cause == null) return;
            Phase phase = job.pendingProduct(key) > 0 ? Phase.OUTPUT : Phase.RETURN;
            double ae = cause == Reason.ME_POWER || cause == Reason.ME_REJECTED ? result.availableAE() : Double.NaN;
            if (old != null && old.reason == cause && old.phase == phase &&
                    old.latest.remaining() == result.remaining() && old.latest.storable() == result.storable()
                    && Double.compare(old.latest.ae(), ae) == 0) {
                d.retry(old, null);
                return;
            }
            record(d, machine, job, null, key, phase, cause,
                    output(key, result.inserted(), result.remaining(), result.storable(), ae), buffer, book.clock.tick);
        } catch (RuntimeException ex) { failures++; }
    }
    private static Reading output(AEKey key, long inserted, long remaining, long storable, double ae) {
        return new Reading("", "", "", "", key instanceof AEFluidKey ? "mB" : "item",
                inserted, remaining, storable, ae);
    }
    private static void release(IvJob job, End outcome) {
        try {
            if (!observing() || book.disrupted.isEmpty()) return;
            var ref = book.disrupted.get(job);
            if (ref != null) ref.host.retire(ref, outcome);
        } catch (RuntimeException ex) { failures++; }
    }
    public static void cancelled(IvJob job) { release(job, End.CANCELLED); }
    public static void removed(IvJob job, boolean reloading) { release(job, reloading ? End.INTERRUPTED : End.REMOVED); }
    // Only after the original StockControl.sameNetwork / online check failed.
    // A zero transfer or a missing hatch alone never establishes an authorization failure.
    private static Reason routeFailure(MEPatternBufferPartMachine buffer, IvJob job) {
        var node = buffer.getMainNode().getNode();
        if (node == null || !node.isActive()) return Reason.ME_NODE;
        if (job.producer == null) return Reason.ME_OFFLINE;
        if (job.networkOwner != null && !job.networkOwner.equals(node.getOwningPlayerProfileId()))
            return Reason.ME_DENIED;
        return Reason.ME_BINDING;
    }

    /** No key was offered. Record the failed route check once per task, never a storage refusal. */
    public static void refundRoute(MetaMachine m, MEPatternBufferPartMachineBase b, IvJob job,
                                   boolean hasGrid, boolean online) {
        try {
            if (m == null || !(b instanceof MEPatternBufferPartMachine buffer)) return;
            var d = get(m, true);
            if (d == null) return;
            var cause = online ? routeFailure(buffer, job) : hasGrid ? Reason.ME_NODE : Reason.ME_OFFLINE;
            var old = d.find(d.binding(job), null);
            if (old != null && old.phase == Phase.REFUND && old.reason == cause && old.last == book.clock.tick) return;
            record(d, m, job, null, null, Phase.REFUND, cause, Reading.NONE, buffer, book.clock.tick);
        } catch (RuntimeException ex) { failures++; }
    }
    public static MetaMachine refundController(MEPatternBufferPartMachineBase b) {
        try { return enabled ? IvBuffers.controller(b) : null; }
        catch (RuntimeException ex) { failures++; return null; }
    }
    public static void refund(MetaMachine m, MEPatternBufferPartMachineBase b, IvJob job, AEKey key,
                              long offered, long inserted, boolean refund) {
        try {
            if (!enabled || m == null || !(b instanceof MEPatternBufferPartMachine buffer)) return;
            var d = get(m, inserted == 0);
            if (d == null) return;
            if (inserted > 0 && d.activeCount == 0) return;
            var route = d.find(d.binding(job), null);
            if (route != null && route.phase == Phase.REFUND)
                d.finish(d.binding(job), null, inserted > 0 ? End.RECOVERED : End.CHANGED, Reading.NONE);
            Object id = refund ? new Refund(key) : key;
            var old = d.find(d.binding(job), id);
            var phase = refund ? Phase.REFUND : Phase.OUTPUT;
            if (inserted > 0) {
                if (old != null && old.phase == phase) d.finish(d.binding(job), id, inserted == offered ? End.RECOVERED : End.ACCEPTING,
                        output(key, inserted, offered - inserted, -1, Double.NaN));
            } else if (old != null && old.phase == phase && old.latest.remaining() == offered) {
                d.retry(old, null);
            } else record(d, m, job, null, key, phase, refund ? Reason.REFUND : Reason.ME_REJECTED,
                    output(key, 0, offered, -1, Double.NaN), buffer, book.clock.tick);
        } catch (RuntimeException ex) { failures++; }
    }

    private static final ThreadLocal<Object> signalTarget = new ThreadLocal<>();
    public static Object controlSource(Object source) {
        Object previous = signalTarget.get();
        if (source == null) signalTarget.remove();
        else signalTarget.set(source);
        return previous;
    }
    private static void control(Device d, MetaMachine machine, boolean allowed) {
        var prior = d.find(MACHINE, Phase.CONTROL);
        if (allowed && prior != null) d.finish(MACHINE, Phase.CONTROL, End.RECOVERED, Reading.NONE);
        if (!allowed && prior == null) {
            Object target = signalTarget.get();
            boolean redstone = target == machine || target != null && machine instanceof IRecipeLogicMachine holder
                    && holder.getRecipeLogic() == target;
            record(d, machine, null, null, null, Phase.CONTROL,
                    redstone ? Reason.REDSTONE : Reason.DISABLED, Reading.NONE, null, book.clock.tick);
        }
    }
    public static void switched(RecipeLogic logic) {
        try {
            if (!(logic.machine instanceof WorkableMultiblockMachine m) || !m.isFormed()) return;
            var d = get(m, true);
            if (d == null) return;
            boolean allowed = logic.isWorkingEnabled();
            control(d, m, allowed);
            if (!allowed) d.transition(Mode.PAUSED, Reason.DISABLED);
            else if (d.mode == Mode.PAUSED) d.transition(logic.isIdle() ? Mode.IDLE : Mode.QUEUE, Reason.UNKNOWN);
        } catch (RuntimeException ex) { failures++; }
    }

    public static void pattern(MEPatternBufferPartMachine buffer, IvJob job, boolean empty) {
        try {
            if (!observing() || job.cancelled || job.done()) return;
            var m = IvBuffers.controller(buffer);
            var d = get(m, true);
            if (d == null) return;
            var scene = FaultFacts.capture(m, job, null, null, buffer, null, Phase.CONTROL);
            var event = d.note(job.id, empty ? Reason.PATTERN : Reason.FINGERPRINT, scene, Reading.NONE, End.SNAPSHOT);
            event.source = new java.lang.ref.WeakReference<>(buffer);
            event.job = new java.lang.ref.WeakReference<>(job);
            if (scene.link() != null) com.gtl.enhancedcore.common.ordertrace.FaultTargets.track(job);
        } catch (RuntimeException ex) { failures++; }
    }
    public static void modeChanged(WorkableMultiblockMachine m, int old, int current) {
        try {
            if (!observing() || old == current || !m.isFormed() || old < 0 || current < 0) return;
            var d = get(m, false);
            if (d == null || d.lastIV >= book.clock.tick - 1 || d.mode == Mode.IDLE) return;
            var logic = m.getRecipeLogic();
            var recipe = logic.getLastRecipe();
            var types = m.getRecipeTypes();
            if (logic.isIdle() || recipe == null || old >= types.length || current >= types.length
                    || recipe.recipeType != types[old]) return;
            var scene = FaultFacts.capture(m, null, logic, null, null, recipe, Phase.CONTROL);
            d.note(MACHINE, Reason.MODE, scene,
                    Reading.amount(Integer.toString(old + 1), Integer.toString(current + 1), "mode"), End.SWITCHED);
        } catch (RuntimeException ex) { failures++; }
    }

    public static void structure(WorkableMultiblockMachine m, boolean formed, boolean unloaded) {
        try {
            var d = get(m, formed);
            if (d == null) return;
            var logic = m.getRecipeLogic();
            if (formed) {
                var event = d.find(MACHINE, null);
                if (event != null && event.phase == Phase.STRUCTURE && m.isRecipeLogicAvailable())
                    d.finish(MACHINE, null, End.RECOVERED, Reading.NONE);
                control(d, m, logic.isWorkingEnabled());
                if (!logic.isWorkingEnabled()) d.transition(Mode.PAUSED, Reason.DISABLED);
                else if (d.mode == Mode.UNKNOWN || event != null && event.phase == Phase.STRUCTURE)
                    d.transition(logic.isIdle() ? Mode.IDLE : Mode.QUEUE, Reason.UNKNOWN);
            } else if (d.tasks > 0 || d.mode == Mode.WORK || d.mode == Mode.PARTIAL
                    || d.mode == Mode.BLOCKED || logic.getLastRecipe() != null && !logic.isIdle()) {
                var reason = unloaded ? Reason.PARTS : Reason.STRUCTURE;
                record(d, m, null, logic, null, Phase.STRUCTURE, reason, Reading.NONE, null, book.clock.tick);
                d.transition(logic.isWorkingEnabled() ? Mode.BLOCKED : Mode.PAUSED, reason);
            } else d.transition(Mode.UNKNOWN, Reason.UNKNOWN);
        } catch (RuntimeException ex) { failures++; }
    }

    public static void detached(MetaMachine m) {
        try { unload(m); }
        catch (RuntimeException ex) { failures++; }
    }

    private static void recipe(Device d, GTRecipe recipe) {
        if (recipe != null && d.ordinaryRecipe != null && !d.ordinaryRecipe.equals(recipe.id)) {
            d.finish(MACHINE, null, End.REPLACED, Reading.NONE);
            d.weakSince = -1;
        }
        d.ordinaryRecipe = recipe == null ? null : recipe.id;
    }

    /** The existing, final pre-payment gate rejected this candidate. No IO is repeated. */
    public static void admission(MetaMachine m, GTRecipe recipe) {
        try {
            if (!enabled || !(m instanceof WorkableMultiblockMachine machine)) return;
            var d = get(m, false);
            if (d == null || d.gridTick != book.clock.tick || d.grid == null || d.lastIV == book.clock.tick) return;
            var logic = machine.getRecipeLogic();
            if (!logic.isWorkingEnabled()) return;
            recipe(d, recipe);
            record(d, m, null, logic, null, Phase.PREPARE, d.gridReason, d.grid, null, book.clock.tick, recipe);
            d.gridTick = -1;
            if (d.lastWork != book.clock.tick) d.transition(Mode.BLOCKED, d.gridReason);
        } catch (RuntimeException ex) { failures++; }
    }

    public static void output(IRecipeLogicMachine holder, GTRecipe batch, boolean accepted) {
        try {
            if (!enabled || batch == null || !(holder instanceof WorkableMultiblockMachine m)) return;
            var d = get(m, !accepted);
            if (d == null || d.lastIV == book.clock.tick || accepted && d.activeCount == 0) return;
            var e = d.find(MACHINE, null);
            if (accepted) {
                if (e == null || e.phase != Phase.OUTPUT || !batch.id.equals(d.ordinaryRecipe)) return;
                d.finish(MACHINE, null, End.RECOVERED, Reading.NONE);
                if (d.mode == Mode.BLOCKED) d.transition(Mode.QUEUE, Reason.UNKNOWN);
                return;
            }
            recipe(d, batch);
            record(d, m, null, holder.getRecipeLogic(), null, Phase.OUTPUT, Reason.OUTPUT, Reading.NONE,
                    null, book.clock.tick, batch);
            if (d.lastWork != book.clock.tick) d.transition(Mode.BLOCKED, Reason.OUTPUT);
        } catch (RuntimeException ex) { failures++; }
    }

    public static void ordinary(RecipeLogic logic, int before) {
        try {
            if (!enabled || !(logic.machine instanceof WorkableMultiblockMachine m)) return;
            var d = get(m, true);
            if (d == null || d.lastIV == book.clock.tick) return;
            var recipe = logic.getLastRecipe();
            recipe(d, recipe);
            if (logic.getProgress() > before) {
                d.lastWork = book.clock.tick;
                d.weakSince = d.gridTick = -1;
                var prior = d.activeCount > 0 ? d.find(MACHINE, null) : null;
                if (prior != null)
                    d.finish(MACHINE, null, prior.phase == Phase.OUTPUT ? End.REPLACED : End.RECOVERED, Reading.NONE);
                d.transition(Mode.WORK, Reason.UNKNOWN);
                return;
            }
            if (!logic.isWorkingEnabled()) { switched(logic); return; }
            if (recipe == null || logic.isIdle()) { idle(logic); return; }
            Reason cause = d.gridTick == book.clock.tick ? d.gridReason
                    : FaultFacts.working(logic instanceof IRecipeStatus status ? status.getWorkingStatus() : null);
            long at = book.clock.tick;
            if (cause == Reason.STALLED) {
                at = d.suspectedStall();
                if (at < 0) return;
            } else d.weakSince = -1;
            Reading read = d.gridTick == book.clock.tick ? d.grid : Reading.NONE;
            var prior = d.find(MACHINE, null);
            if (cause == Reason.ENERGY && prior != null && prior.reason == cause) read = prior.latest;
            else if (cause == Reason.ENERGY && m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine electric
                    && electric.getEnergyContainer() != null) {
                read = Reading.amount(Long.toString(RecipeHelper.getInputEUt(recipe)),
                        Long.toString(electric.getEnergyContainer().getEnergyStored()), "EU");
            }
            record(d, m, null, logic, null, cause == Reason.OUTPUT ? Phase.OUTPUT : Phase.RUN, cause, read, null, at);
            if (d.lastWork != book.clock.tick) {
                d.transition(Mode.BLOCKED, cause);
                if (cause == Reason.STALLED) d.changed = Math.min(d.changed, at);
            }
        } catch (RuntimeException ex) { failures++; }
    }

    public static void idle(RecipeLogic logic) {
        try {
            if (!(logic.machine instanceof WorkableMultiblockMachine m)) return;
            var d = get(m, false);
            if (d == null || d.lastIV == book.clock.tick || !m.isFormed() || !logic.isWorkingEnabled()) return;
            var e = d.find(MACHINE, null);
            if (e != null && e.phase == Phase.STRUCTURE) return;
            if (e != null && e.phase == Phase.PREPARE && e.paymentKnown
                    && com.gtl.enhancedcore.common.grid.GridInsights.reserveBlocked(m)) return;
            d.finish(MACHINE, null, End.REMOVED, Reading.NONE);
            d.ordinaryRecipe = null;
            d.weakSince = -1;
            d.transition(Mode.IDLE, Reason.UNKNOWN);
        } catch (RuntimeException ex) { failures++; }
    }
}
