package com.gtl.enhancedcore.common.parallelcheck;

import static com.gtl.enhancedcore.common.parallelcheck.ParallelDecision.*;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.capability.IParallelHatch;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.grid.GridFlow;
import com.gtl.enhancedcore.common.machine.hatch.ThreadHatches;
import java.math.BigInteger;
import java.text.NumberFormat;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Translation keys and exact values only. The rendering host owns widths and abbreviation. */
final class ParallelText {
    static final String PREFIX = "gtl_enhancedcore.parallel_check.";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final ThreadLocal<NumberFormat> NUMBER = ThreadLocal.withInitial(() -> NumberFormat.getIntegerInstance(Locale.US));
    static Component tr(String key, Object... args) { return Component.translatable(PREFIX + key, args); }
    static String clock(long at) { return TIME.format(Instant.ofEpochMilli(at)); }
    static String n(long value) { return value >= 0 && value < 1000 ? Long.toString(value) : NUMBER.get().format(value); }
    static String n(BigInteger value) { return value.bitLength() < 64 ? n(value.longValue()) : NUMBER.get().format(value); }
    static Component number(long value) { return value < 0 ? tr("unchecked") : Component.literal(n(value)); }
    static Component number(BigInteger wide, long value) { return wide == null ? number(value) : Component.literal(n(wide)); }
    static Component reason(Reason why) { return tr("reason." + why.name().toLowerCase(Locale.ROOT)); }
    private static String pct(long ticks, long total) {
        if (total == 0) return "—";
        long tenths = (ticks * 1000 + total / 2) / total;
        return tenths / 10 + "." + tenths % 10 + "%";
    }

    static Component cause(ParallelRecord r) {
        var b = r.bounds;
        if (r.reason == Reason.MATERIAL) {
            var row = r.limiting();
            if (row != null && row.key() != null) return tr("short", row.key().getDisplayName());
        }
        if (r.reason == Reason.TAIL || r.reason == Reason.DISPATCH || r.reason == Reason.DEMAND)
            return tr("small." + r.reason.name().toLowerCase(Locale.ROOT), n(b.before));
        if (r.reason == Reason.SHARE_TASKS && b.competitors == 2) return tr("two_tasks");
        return reason(r.reason);
    }
    static Component headline(ParallelRecord r) {
        var b = r.bounds;
        if (r.stage == Stage.OUTPUT) return tr("return", number(b.actual));
        if (!r.live()) return tr("previous", number(b.actual), clock(r.at));
        if (r.stage == Stage.REJECTED && b.grant > 0) return tr("rejected", n(b.grant), cause(r));
        if (b.actual < 0) return cause(r);
        return tr("headline", n(b.actual), cause(r));
    }
    static Component tip(ParallelSignals s, ParallelRecord r) {
        Reason why = r == null ? Reason.IDLE : r.reason;
        return tr("tip." + switch (why) {
            case SHARE_TASKS, SHARE_ORDERS, ROTATION, THREADS, CAPACITY -> "threads";
            case MATERIAL -> r.generation > 0 && r.limiting() != null && r.limiting().key() != null ? "stock" : "check";
            case JOINT -> "joint";
            case DISPATCH, DEMAND, TAIL -> "small";
            case FULL, EXEMPT -> "full";
            case CHAMBER -> "chamber";
            case FIXED, RECIPE -> "fixed";
            case POWER, VOLTAGE, POWER_LIMIT, TIME_LIMIT, POWER_SLOW, OFFLINE -> "power";
            case RESERVE -> "reserve";
            case DELIVERY -> "return";
            case PASSIVE -> "passive";
            case LOCK -> "lock";
            case IDLE, PAUSED, CANCELLED -> "idle";
            case CONDITION, COMPUTATION, REJECTED, HALTED -> "conditions";
            case TEMPERATURE -> "heat";
            case RESEARCH -> "research";
            default -> "unknown";
        });
    }
    static Component recentTitle(ParallelWindow w) {
        if (w == null || w.observed() == 0) return tr("observe");
        var first = w.main();
        if (w.observed() < 40) return tr("short_sample", reason(first), w.observed());
        return tr("recent", reason(first), pct(w.ticks(first), w.observed()), w.observed());
    }
    static List<Component> recentRows(ParallelSignals s) {
        var w = ParallelCheckAccess.window(s);
        if (w == null || w.observed() == 0) return List.of(tr("observe"));
        var result = new ArrayList<Component>();
        result.add(recentTitle(w));
        result.add(tr("observed", w.observed(), w.missing(), w.elapsedMillis() / 1000 + "." + w.elapsedMillis() / 100 % 10));
        result.add(tr("working", w.working(), w.demand()));
        result.add(tr("denominator"));
        for (var reason : Reason.values()) {
            int ticks = w.ticks(reason);
            if (reason != Reason.UNKNOWN && ticks > 0)
                result.add(tr("period", reason(reason), ticks, pct(ticks, w.observed())));
        }
        if (w.observed() >= 600 && w.ticks(w.main()) * 2 >= w.observed()) {
            var m = s.host.get();
            if (w.main() == Reason.THREADS && s.pool > s.used && s.queued > 0 && ThreadHatches.extra(m) > 0)
                result.add(tr("upgrade_threads"));
            if (w.main() == Reason.CAPACITY && s.queued > 0 && s.pool > 0 && s.used >= s.pool
                    && m instanceof WorkableMultiblockMachine machine && machine.getParts().stream().anyMatch(IParallelHatch.class::isInstance))
                result.add(tr("upgrade_pool"));
            if (w.main() == Reason.DISPATCH && s.smallRuns >= 2) result.add(tr("dispatch_tip"));
        }
        return result;
    }
    static Component source(ParallelRecord r) {
        return tr(r.rule != null ? "passive" : r.link != null ? "order" : r.mode == Mode.ORDINARY ? "ordinary" : "isolated");
    }
    static Component summary(ParallelRecord r) {
        var b = r.bounds;
        if (r.mode == Mode.ORDINARY && r.reason != Reason.MATERIAL) return tr("basic", number(b.actual), number(r.threads));
        if (r.stage == Stage.OUTPUT) return tr("completed", n(r.completed), n(r.remaining));
        if (r.conditionNeed >= 0 && r.conditionHave >= 0)
            return tr(r.reason == Reason.TEMPERATURE ? "heat" : "tier", n(r.conditionNeed), n(r.conditionHave));
        if (r.reason == Reason.THREADS && b.threads > 0) return tr("open_lanes", Math.max(0, b.slots), b.threads);
        if (r.reason == Reason.CAPACITY && b.pool >= 0) return tr("pool", n(b.pool), number(b.wideOccupied, b.occupied), number(b.free));
        if (r.reason == Reason.RESERVE && r.needsResume) return tr("resume_wait");
        if (r.reason == Reason.POWER && r.required != null && r.powerAt == r.last && r.input != null)
            return tr("short_power", n(r.required), n(r.input));
        if (r.mode == Mode.FURNACE && r.chamber >= 0)
            return tr("chamber", r.chamber + 1, number(b.shares), number(b.modified));
        if (b.freePath) return tr("independent", number(b.actual));
        if (r.reason == Reason.MATERIAL) {
            var row = r.limiting();
            if (row != null) return tr("quantity", n(row.each()), n(row.available()), unit(row.key()));
        }
        if (r.mode == Mode.ORDINARY) return tr("basic", number(b.actual), number(r.threads));
        if (r.reason == Reason.DISPATCH || r.reason == Reason.DEMAND || r.reason == Reason.TAIL)
            return tr("need", number(b.free), number(b.before));
        if (r.reason == Reason.POWER_SLOW && r.paid != null) return tr("payment", n(r.required), n(r.paid));
        return tr("wants", number(b.free), number(b.want));
    }
    static Component unit(AEKey key) { return key == null ? Component.empty() : tr(key instanceof AEFluidKey ? "mb" : "items"); }
    static long target(ParallelRecord r, long requested) {
        if (requested > 0) return requested;
        var b = r.bounds;
        if (b.fit > 0 && b.limit > b.fit && b.fit <= Long.MAX_VALUE / 4) return Math.min(b.limit, b.fit * 4);
        return Math.max(1, b.limit);
    }
    static Component gap(MaterialBound<AEKey> row, long target) {
        var amount = row.shortage(target);
        return amount == null ? tr("joint") : tr("gap", n(target), n(amount), unit(row.key()));
    }
    /** Count the remaining rows, but translate and format only the requested page. */
    static final class EvidencePage {
        final List<Component> entries;
        final AEKey[] materials;
        final int offset, end;
        int size;
        EvidencePage(int offset, int limit) {
            this.offset = offset;
            end = offset + limit;
            entries = new ArrayList<>(limit);
            materials = new AEKey[limit];
        }
        void material(AEKey key, java.util.function.Supplier<Component> text) {
            int index = size++;
            if (index >= offset && index < end) {
                entries.add(text.get());
                materials[index - offset] = key;
            }
        }
        void add(java.util.function.Supplier<Component> text) { material(null, text); }
        boolean more() { return size > end; }
    }
    static EvidencePage evidence(ServerPlayer player, ParallelRecord r, long reference, int cursor, int limit) {
        var b = r.bounds;
        var rows = new EvidencePage(cursor, limit);
        rows.add(() -> headline(r));
        if (r.conditionNeed >= 0 && r.conditionHave >= 0) rows.add(() -> summary(r));
        if ((r.stage == Stage.OUTPUT || !r.live() || r.reason != r.start) && r.start != null) rows.add(() -> tr("started", clock(r.at), reason(r.start)));
        var other = b.companion(r.start == null ? r.reason : r.start);
        if (other != null) rows.add(() -> tr("also", reason(other)));
        if (r.mode != Mode.ORDINARY) {
            if (r.mode == Mode.FURNACE) rows.add(() -> tr("chamber", number(r.chamber < 0 ? -1 : r.chamber + 1), number(b.shares), number(b.modified)));
            else rows.add(() -> b.freePath ? tr("independent", number(b.actual)) : tr("allocation", number(b.want), number(b.grant)));
            rows.add(() -> tr("commit", number(b.reserved), number(b.actual)));
            if (r.total > 0) rows.add(() -> tr("operations", n(r.total), n(r.remaining)));
            if (b.modified >= 0 && r.mode != Mode.FURNACE) rows.add(() -> tr("modified", number(b.modified), number(b.shares)));
            if (b.pool >= 0) rows.add(() -> tr("pool", n(b.pool), number(b.wideOccupied, b.occupied), number(b.free)));
            if (b.threads > 0) rows.add(() -> b.competitors < 0 ? tr("open_lanes", Math.max(0, b.slots), b.threads)
                    : tr("slots", number(Math.max(0, b.slots)), number(b.threads), number(b.competitors)));
            if (b.cap >= 0) rows.add(() -> tr(r.mode == Mode.FURNACE ? "share_limit" : "cap", n(b.cap)));
            rows.add(() -> tr("remain", number(b.before), number(b.completed)));
            if (r.multiplier > 0) rows.add(() -> tr(r.dispatched > 0 ? "dispatch" : "multiplier",
                    n(r.dispatched > 0 ? r.dispatched : r.multiplier), n(r.scale), n(r.total)));
            var goal = r.goal == null ? null : r.goal.get();
            if (goal != null) rows.add(() -> tr("goal", goal.getDisplayName(), n(r.goalAmount), unit(goal)));
            if (r.rule != null) rows.add(() -> tr("rule", r.rule.toString()));
            if (r.link != null) rows.add(() -> tr("order_id", r.link.order().toString()));
            rows.add(() -> tr("slot", source(r), number(r.slot < 0 ? -1 : r.slot + 1), number(b.number)));
            rows.add(() -> tr("mode." + r.mode.name().toLowerCase(Locale.ROOT)));
        } else {
            rows.add(() -> summary(r));
            if (b.cap > 0) rows.add(() -> tr("cap", n(b.cap)));
            rows.add(() -> tr("mode.ordinary"));
            rows.add(() -> tr("limited"));
        }
        if (b.fit >= 0 && b.limit > 0)
            rows.add(() -> tr(b.fit < b.limit ? "match" : "at_least", n(b.limit), n(b.fit)));
        else if (!r.materials.isEmpty() || r.mode != Mode.ORDINARY) rows.add(() -> tr("not_matched"));
        if (r.retries > 0) rows.add(() -> tr("retry", n(r.retries), clock(r.last)));
        if (r.duration > 0) rows.add(() -> r.totalCwu >= 0 ? tr("cwu", number(r.cwu), n(r.totalCwu))
                : tr("progress", n(r.elapsed), n(r.duration)));
        if (r.supply != null) rows.add(() -> tr("supply." + r.supply.name().toLowerCase(Locale.ROOT)));
        if (r.powerAt > 0) rows.add(() -> tr("power_time", clock(r.powerAt)));
        if (r.netDelta != null) rows.add(() -> tr("net_delta", n(r.netDelta)));
        if (r.opening != null) rows.add(() -> tr("first_payment", n(r.opening)));
        if (r.startupStock != null) rows.add(() -> tr("start_stock", n(r.startupStock)));
        if (r.required != null) rows.add(() -> tr("due", n(r.required)));
        if (r.nominalVoltage > 0) rows.add(() -> tr("voltage", n(r.nominalVoltage)));
        if (r.available != null && (r.supply != Supply.WIRELESS && r.supply != Supply.GRID ||
                r.account != null && r.account.equals(GridFlow.account(player.getUUID()))))
            rows.add(() -> tr("available", n(r.available)));
        if (r.paid != null) rows.add(() -> tr("paid", n(r.paid)));
        else if (r.checked) rows.add(() -> tr("unpaid"));
        if (r.installed >= 0) rows.add(() -> tr("installed", n(r.installed)));
        if (r.input != null) rows.add(() -> tr("rate", n(r.input)));
        if (r.machinePaid != null && r.paid != null && r.machinePaid.compareTo(r.paid) >= 0)
            rows.add(() -> tr("others", n(r.machinePaid.subtract(r.paid))));
        else if (r.machinePaid != null && r.machinePaid.signum() > 0 && r.reason == Reason.POWER)
            rows.add(() -> tr("other_paid", n(r.machinePaid)));
        if (r.bufferEU != null) rows.add(() -> tr("local", n(r.bufferEU)));
        if (r.balance != null && r.floor != null && r.resume != null && r.account != null && r.account.equals(GridFlow.account(player.getUUID()))) {
            rows.add(() -> tr("balance", n(r.balance)));
            rows.add(() -> tr("reserve", n(r.floor), n(r.resume)));
            if (r.needsResume) rows.add(() -> tr("resume_wait"));
            rows.add(() -> tr("spare", n(r.needsResume ? BigInteger.ZERO : r.balance.subtract(r.floor).max(BigInteger.ZERO))));
        }
        if (r.cost != null && r.totalCwu < 0) rows.add(() -> tr("cost", n(r.cost)));
        if (r.left != null && r.totalCwu < 0) rows.add(() -> tr("debt", n(r.left)));
        if (r.required != null) rows.add(() -> {
            long target = target(r, reference);
            var projected = sameTierDemand(r.confirmedUnitEUt, b.actual, r.required, target, b.limit);
            return projected == null ? tr("no_forecast")
                    : tr("power_reference", n(r.confirmedUnitEUt), n(target), n(projected));
        });
        for (var line : r.lines) {
            rows.add(() -> tr("recipe", line.recipe().toString()));
            rows.add(() -> tr("line", number(line.wanted()), number(line.actual())));
        }
        for (var row : r.materials) {
            if (row.ambiguous()) { rows.add(() -> tr("joint")); continue; }
            var key = row.key();
            rows.material(key, () -> tr(row.joint() ? "combined" : "material", key == null ? tr("unconfirmed") : key.getDisplayName()));
            rows.add(() -> tr("quantity", n(row.each()), n(row.available()), unit(key)));
            if (row.fixed().signum() > 0) rows.add(() -> tr("fixed", n(row.fixed()), unit(key)));
            if (row.chance()) rows.add(() -> tr("chance"));
            if (b.fit < b.limit && !row.ambiguous() && !row.partial() && row.each().signum() > 0) rows.add(() -> tr("support", n(row.support())));
            rows.add(() -> gap(row, target(r, reference)));
        }
        rows.add(() -> tr("recipe", r.recipe.toString()));
        rows.add(() -> tr("type", r.type.toString()));
        if (r.mode != Mode.ORDINARY) rows.add(() -> tr("task", r.task.toString()));
        if (r.batch > 0) rows.add(() -> tr("batch", Long.toString(r.batch), clock(r.at)));
        if (r.truncated) rows.add(() -> tr("partial"));
        return rows;
    }
}
