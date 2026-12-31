package com.gtl.enhancedcore.common.parallelcheck;

import static com.gtl.enhancedcore.common.parallelcheck.ParallelDecision.*;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gtl.enhancedcore.common.machine.dt3.Dt3Logic;
import com.gtl.enhancedcore.common.machine.galaxy.GalaxyPower;
import com.gtl.enhancedcore.common.production.OrdinaryEvents;
import com.gtl.enhancedcore.common.recipe.GalaxyRecipeBatch;
import com.gtl.enhancedcore.common.recipe.iv.IvNativeMatchContext;
import com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic;
import java.lang.ref.WeakReference;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import org.gtlcore.gtlcore.api.machine.multiblock.IParallelInfo;
import org.gtlcore.gtlcore.api.recipe.IGTRecipe;

/** GT/ADD has no IV order. Only a successful commit can promote an admission observation. */
public final class OrdinaryParallel {
    private OrdinaryParallel() {}
    public interface Admissions {
        Batch parallelCheck$admissions(GTRecipe recipe);
    }
    /** Scalar observations from the final ADD batch only. No recipe instances escape admission. */
    public static final class Batch {
        private final List<ParallelRecord.Line> rows = new ArrayList<>(4);
        private long operations;
        private int lanes;
        private boolean overflow;
        public void measured(com.gtladd.gtladditions.common.data.ParallelData data, int index, long admitted) {
            try {
                if (index < data.getOriginRecipeList().size())
                    line(data.getOriginRecipeList().get(index), MISSING, admitted);
            } catch (RuntimeException failure) { ParallelSignals.errors++; overflow = true; }
        }
        public void line(GTRecipe origin, long requested, long admitted) {
            try {
                if (operations > Long.MAX_VALUE - admitted) overflow = true;
                else operations += admitted;
                lanes++;
                if (rows.size() < 16) rows.add(new ParallelRecord.Line(origin.id, origin.recipeType.registryName, requested, admitted));
            } catch (RuntimeException ex) { ParallelSignals.errors++; overflow = true; }
        }
    }
    public static Batch monitor(RecipeLogic logic, GTRecipe recipe) {
        try {
            if (recipe == null || !(logic.machine instanceof MetaMachine m) || m.isRemote()
                    || logic instanceof com.gtl.enhancedcore.common.recipe.ThreadLimitedRecipeLogic) return null;
            return new Batch();
        } catch (RuntimeException failure) { ParallelSignals.errors++; return null; }
    }
    /** The production meter already took both readings. This is a net buffer change, not a wireless receipt. */
    public static void measuredWork(RecipeLogic logic, GTRecipe recipe, BigInteger paid, boolean local) {
        try {
            var s = ParallelSignals.find(logic.machine);
            if (s == null || s.mode != Mode.ORDINARY || s.ordinary == null || !(logic.machine instanceof MetaMachine m)
                    || !(m.getLevel() instanceof ServerLevel level) || !s.ordinary.recipe.equals(recipe.id)
                    || !s.ordinary.type.equals(recipe.recipeType.registryName)) return;
            s.advancedTick = level.getServer().getTickCount();
            s.ordinary.netDelta = local && paid.signum() > 0 ? paid : null;
            if (s.ordinary.netDelta != null) s.ordinary.powerAt = System.currentTimeMillis();
        } catch (RuntimeException failure) { ParallelSignals.errors++; }
    }
    public static void committed(RecipeLogic logic, Batch batch) {
        try {
            if (batch == null || !(logic.machine instanceof MetaMachine m) || m.isRemote() || !logic.isWorking()
                    || logic.getDuration() <= 0 || logic.getLastRecipe() == null) return;
            var s = ParallelSignals.state(m, Mode.ORDINARY);
            if (s == ParallelSignals.NONE) return;
            start(s, logic, logic.getLastRecipe(), true);
            var row = s.ordinary;
            row.bounds.actual = s.actual = batch.overflow ? MISSING : batch.operations;
            row.lines = List.copyOf(batch.rows);
            row.threads = s.running = batch.lanes;
            row.start = row.reason = Reason.ORDINARY;
            row.truncated = batch.overflow || batch.lanes > row.lines.size();
        } catch (RuntimeException ex) { ParallelSignals.errors++; }
    }
    private static final class Probe {
        WeakReference<MetaMachine> machine;
        WeakReference<GTRecipe> confirmed;
        WeakReference<GTRecipe> multiplied;
        long factor, unit;
        int fixedDuration;
        boolean pendingCopy;
        long limit, fit;
        int tick;
        boolean ambiguous;
        long checking, per, available, support;
        AEKey bucket, proven;
        boolean chance;
    }
    private static final ThreadLocal<Probe> PROBE = ThreadLocal.withInitial(Probe::new);

    public static void beginInput(Object holder, int limit) {
        var p = PROBE.get();
        p.checking = 0; p.bucket = null;
        p.multiplied = null; p.pendingCopy = false;
        try {
            if (limit > 1 && holder instanceof MetaMachine m && m.getLevel() instanceof ServerLevel l
                    && l.getServer().isSameThread() && IvNativeMatchContext.forMachine(holder) == null)
                p.checking = limit;
        } catch (RuntimeException ignored) { ParallelSignals.errors++; }
    }
    /** No lookup, predicate, slot transfer or probability roll. Never retain the bucket's mutable stack. */
    public static void stock(it.unimi.dsi.fastutil.objects.Object2LongMap<?> needs, long per, long available,
                             it.unimi.dsi.fastutil.objects.Object2LongMap.Entry<?> matched) {
        var p = PROBE.get();
        if (p.checking <= 0 || per <= 0 || available < per) return;
        long support = available / per;
        if (support >= p.checking) return;
        try {
            if (needs.size() != 1) return;
            var source = matched.getKey();
            AEKey key = null;
            if (source instanceof net.minecraft.world.item.ItemStack item && !item.hasTag()) key = AEItemKey.of(item);
            if (source instanceof com.lowdragmc.lowdraglib.side.fluid.FluidStack fluid && !fluid.hasTag())
                key = AEFluidKey.of(fluid.getFluid());
            if (key == null) return;
            p.bucket = key; p.per = per; p.available = available;
            p.checking = p.support = support;
        } catch (RuntimeException ignored) { ParallelSignals.errors++; }
    }
    public static void inputs(Object holder, GTRecipe recipe, long limit, long fit) {
        var p = PROBE.get();
        p.checking = 0;
        p.multiplied = null; p.pendingCopy = false;
        p.proven = null;
        try {
            if (!(holder instanceof MetaMachine m) || !(m.getLevel() instanceof ServerLevel l)
                    || !l.getServer().isSameThread() || IvNativeMatchContext.forMachine(holder) != null) return;
            int now = l.getServer().getTickCount();
            if (p.machine == null || p.machine.get() != m || p.confirmed == null || p.confirmed.get() != recipe || p.tick != now) {
                p.confirmed = null;
                if (fit <= 0 || fit >= limit && ParallelSignals.find(m) == null) return;
                if (p.machine == null || p.machine.get() != m) p.machine = new WeakReference<>(m);
                p.confirmed = new WeakReference<>(recipe);
                p.ambiguous = false;
            } else if (p.limit != limit || p.fit != fit) p.ambiguous = true;
            p.limit = limit; p.fit = fit;
            if (p.bucket != null && p.support == fit && fit < limit) {
                var cap = p.bucket instanceof AEItemKey ? ItemRecipeCapability.CAP : FluidRecipeCapability.CAP;
                var list = recipe.inputs.get(cap);
                if (list != null && list.size() == 1 && list.getFirst().chance > 0 && !recipe.tickInputs.containsKey(cap)) {
                    p.proven = p.bucket;
                    p.chance = list.getFirst().chance < list.getFirst().maxChance;
                }
            }
            p.tick = now;
            p.pendingCopy = !p.ambiguous && limit > 1 && fit > 1;
        } catch (RuntimeException ex) { ParallelSignals.errors++; }
    }
    private static long fixedPower(GTRecipe recipe) {
        if (recipe.tickInputs.size() != 1 || !recipe.tickOutputs.isEmpty()
                || recipe.data.getBoolean("duration_is_total_cwu") || recipe.data.contains(GalaxyPower.EU_TAG)
                || recipe.data.contains(GalaxyRecipeBatch.OPERATIONS_TAG) || recipe.data.contains("gtlcore:actual_parallels"))
            return MISSING;
        var amounts = recipe.tickInputs.get(EURecipeCapability.CAP);
        if (amounts == null || amounts.size() != 1) return MISSING;
        var eu = amounts.getFirst();
        return eu.content instanceof Long value && eu.chance > 0 && eu.chance == eu.maxChance ? value : MISSING;
    }
    /** Capture the original GT copy at the end of doParallelRecipes. Never invoke a modifier for a preview. */
    public static void multiplied(GTRecipe input, IRecipeLogicMachine machine, int limit, boolean changeDuration,
                                  com.mojang.datafixers.util.Pair<GTRecipe,Integer> copy) {
        var p = PROBE.get();
        if (!p.pendingCopy) return;
        p.pendingCopy = false;
        try {
            if (changeDuration || copy == null || p.machine.get() != machine || p.confirmed.get() != input
                    || p.limit != limit || copy.getSecond() == null || copy.getSecond() < 2
                    || copy.getSecond() > p.fit || IGTRecipe.of(input).getRealParallels() != 1) return;
            var out = copy.getFirst();
            long k = copy.getSecond(), unit = fixedPower(input);
            if (out == null || out == input || input.duration <= 0 || out.duration != input.duration
                    || unit <= 0 || unit > Long.MAX_VALUE / k || fixedPower(out) != unit * k
                    || IGTRecipe.of(out).getRealParallels() != k) return;
            p.multiplied = new WeakReference<>(out);
            p.factor = k; p.unit = unit; p.fixedDuration = input.duration;
        } catch (RuntimeException ex) { ParallelSignals.errors++; }
    }
    public static void started(RecipeLogic logic, GTRecipe recipe) {
        try {
            if (logic instanceof com.gtl.enhancedcore.common.recipe.ThreadLimitedRecipeLogic
                    || !(logic.machine instanceof MetaMachine m) || m.isRemote() || logic.getLastRecipe() != recipe
                    || !logic.isWorking() || logic.getDuration() <= 0) return;
            var s = ParallelSignals.state(m, Mode.ORDINARY);
            if (s == ParallelSignals.NONE) return;
            start(s, logic, recipe, true);
        } catch (RuntimeException ex) { ParallelSignals.errors++; }
    }
    private static void start(ParallelSignals s, RecipeLogic logic, GTRecipe recipe, boolean confirmed) {
        int n = 1;
        long actual = recipe.data.contains(GalaxyRecipeBatch.OPERATIONS_TAG)
                ? recipe.data.getLong(GalaxyRecipeBatch.OPERATIONS_TAG)
                : recipe.data.contains("gtlcore:actual_parallels") ? recipe.data.getLong("gtlcore:actual_parallels")
                : IGTRecipe.of(recipe).getRealParallels();
        if (logic instanceof OrdinaryEvents.Batch b) {
            n = b.production$threads(recipe);
            long counted = b.production$parallel(recipe);
            if (counted > 0 && !recipe.data.contains("gtlcore:actual_parallels")) actual = counted;
        }
        var r = new ParallelRecord(recipe, s.now, actual > 0 ? actual : MISSING, n, logic.getDuration());
        if (confirmed) r.batch = ParallelSignals.nextBatch();
        r.elapsed = logic.getProgress();
        r.truncated = true;
        if (logic instanceof Admissions add) {
            var details = add.parallelCheck$admissions(recipe);
            if (details != null && !details.overflow && details.lanes == n && details.operations == actual) {
                r.lines = List.copyOf(details.rows);
                r.truncated = n > r.lines.size();
            }
        }
        var probe = PROBE.get();
        boolean sameCopy = probe.multiplied != null && probe.multiplied.get() == recipe;
        if (confirmed && probe.machine != null && probe.machine.get() == logic.machine && probe.tick == s.tick
                && probe.confirmed != null && !probe.ambiguous && (sameCopy || probe.confirmed.get() == recipe
                || probe.confirmed.get() != null && probe.confirmed.get() == logic.getLastOriginRecipe()) && n == 1) {
            r.bounds.fit = probe.fit;
            r.bounds.limit = probe.limit;
            if (sameCopy && actual == probe.factor && !(logic instanceof GTLAddMultipleRecipesLogic)
                    && probe.fixedDuration == r.duration && recipe.duration == r.duration
                    && fixedPower(recipe) == probe.unit * actual) r.confirmedUnitEUt = probe.unit;
            if (actual == probe.fit && probe.fit < probe.limit) {
                r.start = r.reason = Reason.MATERIAL;
                if (probe.proven != null) {
                    r.ordinaryKey = probe.proven;
                    r.materials = List.of(new MaterialBound<>(new WeakReference<>(probe.proven), BigInteger.valueOf(probe.per),
                            BigInteger.ZERO, BigInteger.valueOf(probe.available), probe.chance, false, false, false));
                }
            }
        }
        probe.confirmed = null;
        probe.multiplied = null; probe.pendingCopy = false;
        probe.bucket = probe.proven = null;
        if (recipe.data.contains(GalaxyPower.EU_TAG)) {
            r.required = GalaxyPower.eut(recipe); r.supply = Supply.STELLAR;
        } else {
            long eut = RecipeHelper.getInputEUt(recipe);
            if (eut > 0) r.required = BigInteger.valueOf(eut);
        }
        if (logic.machine instanceof IParallelInfo i) {
            long cap = i.getTheoreticalParallel();
            if (cap > 0) r.bounds.cap = cap;
        }
        if (s.ordinary != null && s.ordinary.live()) s.archive(s.ordinary);
        s.current = s.lastStart = s.ordinary = r;
        s.count = 1; s.running = Math.max(0, n);
        s.lanes = logic instanceof GTLAddMultipleRecipesLogic a ? a.getMultipleThreads() : 1;
        s.wideActual = null;
        s.actual = r.bounds.actual;
        s.revision++;
    }
    static Reason sample(ParallelSignals s, int tick) {
        var m = s.host.get();
        if (!(m instanceof IRecipeLogicMachine machine)) return Reason.UNKNOWN;
        var logic = machine.getRecipeLogic();
        if (logic == null) return Reason.UNKNOWN;
        var r = s.ordinary;
        s.paused = !logic.isWorkingEnabled();
        if (s.paused) return Reason.PAUSED;
        if (logic instanceof Dt3Logic dt3) return furnaces(s, dt3, tick);
        var recipe = logic.getLastRecipe();
        if (recipe == null || logic.isIdle() || logic.getDuration() <= 0) {
            if (r != null && r.live()) s.archive(r);
            s.current = s.ordinary = null; s.running = s.count = 0; s.actual = 0; s.wideActual = null;
            return Reason.IDLE;
        }
        if (r == null || !r.recipe.equals(recipe.id) || !r.type.equals(recipe.recipeType.registryName)) {
            s.now = System.currentTimeMillis();
            start(s, logic, recipe, false); r = s.ordinary;
        }
        if (logic.getProgress() > r.elapsed) s.advancedTick = tick;
        r.elapsed = logic.getProgress(); r.duration = logic.getDuration();
        r.stage = logic.isWaiting() ? Stage.BLOCKED : Stage.RUNNING;
        r.reason = logic.isWaiting() ? Reason.CONDITION : r.start;
        return r.reason;
    }
    private static Reason furnaces(ParallelSignals s, Dt3Logic dt3, int tick) {
        long parallel = 0;
        s.wideActual = null;
        List<ParallelRecord.Line> rows = new ArrayList<>(3);
        for (int i = 0; i < 3; i++) {
            var read = dt3.inspect(i);
            if (read.parallel() <= 0 || read.recipe() == null) continue;
            s.wideActual = plus(s.wideActual, parallel, read.parallel());
            parallel = ParallelSignals.saturating(parallel, read.parallel());
            rows.add(new ParallelRecord.Line(read.recipe(), null, MISSING, read.parallel()));
            if (read.paid() > 0) s.advancedTick = tick;
        }
        s.lanes = 3; s.running = rows.size(); s.count = rows.size(); s.actual = parallel;
        s.dt3 = List.copyOf(rows);
        return rows.isEmpty() ? Reason.IDLE : Reason.ORDINARY;
    }
}
