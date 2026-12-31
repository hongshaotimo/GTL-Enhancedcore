package com.gtl.enhancedcore.common.recipe.iv;

import com.gtl.enhancedcore.common.parallelcheck.ParallelSignals;
import com.gtl.enhancedcore.common.parallelcheck.ParallelEvents;

import com.gtl.enhancedcore.common.production.ProductionMeter;
import com.gtl.enhancedcore.common.production.StockControl;
import com.gtl.enhancedcore.common.grid.GridFlow;
import com.gtl.enhancedcore.common.grid.GridGuard;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.IDataAccessHatch;
import com.gregtechceu.gtceu.api.capability.recipe.*;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.CoilWorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.*;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.logic.*;
import com.gregtechceu.gtceu.common.recipe.condition.ResearchCondition;
import com.gtl.enhancedcore.common.recipe.GridEnergyInputs;
import com.gtl.enhancedcore.common.machine.dt3.Dt3Machine;
import com.gtl.enhancedcore.common.machine.dt3.Dt3Logic;
import org.gtlcore.gtlcore.api.machine.ISuspendableMachine;
import com.gtl.enhancedcore.common.recipe.MachineDiagnostics;
import com.gtladd.gtladditions.api.machine.IWirelessElectricMultiblockMachine;
import com.gtladd.gtladditions.api.machine.logic.chemical.ExoticChemicalUnitLogic;
import com.gtladd.gtladditions.api.machine.trait.IWirelessNetworkEnergyHandler;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import com.gtladd.gtladditions.utils.recipe.RecipeCalculationHelper;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.math.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import org.gtlcore.gtlcore.api.machine.trait.IRecipeCapabilityMachine;
import org.gtlcore.gtlcore.api.recipe.*;
import org.gtlcore.gtlcore.api.recipe.ingredient.LongIngredient;
import org.gtlcore.gtlcore.common.machine.trait.MultipleRecipesLogic;
import org.gtlcore.gtlcore.api.machine.computation.ComputationAmounts;
import org.gtlcore.gtlcore.api.machine.computation.ComputationNetwork;
import org.gtlcore.gtlcore.api.machine.computation.ComputationRecipes;

/**
 * Orders own all material state. The original machine/trait still owns coils, energy, research,
 * computation, maintenance and modules. Explicit IV registrations retain their enhanced limits.
 */
public final class IvNativeEngine {
    private final WorkableMultiblockMachine machine;
    private final RecipeLogic logic;
    private final IvNativeAccess access;
    private final ExoticChemicalUnitLogic chemical;
    private final IRecipeLogicMachine recipeMachine;
    private final IvOrderSelector<Ref> selector = new IvOrderSelector<>();
    private final List<IvOrderSelector<Ref>> furnaces;
    private final IvOrderSelector<Ref> runningSelector = new IvOrderSelector<>();
    private final IvOrderSelector<Ref> deliverySelector = new IvOrderSelector<>();
    private ParallelSignals checks = ParallelSignals.NONE;
    private record Ref(MEPatternBufferPartMachine buffer, IvJob job) {}
    private long currentEUt;
    private BigInteger currentGridEUt = BigInteger.ZERO;
    private String message = "";
    private boolean advanced;
    private boolean fault;
    private int powerRotation;
    // Rebuilt every tick, retaining the last detail for a UUID even across distinct buffers.
    // An open table avoids a linked entry allocation for each queued order on every pass.
    private final Object2ObjectOpenHashMap<UUID, Component> rejectionDetails = new Object2ObjectOpenHashMap<>();
    private final List<Component> machineDetails = new ArrayList<>();
    private final IvIdleOrderPolling idlePolling = new IvIdleOrderPolling();

    public IvNativeEngine(WorkableMultiblockMachine machine, RecipeLogic logic, IvNativeAccess access) {
        this.machine = machine; this.logic = logic; this.access = access;
        chemical = logic instanceof ExoticChemicalUnitLogic unit ? unit : null;
        furnaces = logic instanceof Dt3Logic ? List.of(new IvOrderSelector<>(), new IvOrderSelector<>(), new IvOrderSelector<>()) : List.of();
        recipeMachine = chemical == null ? machine : chemical.getUnitMachine();
        if (!IvMachineScope.nativeTarget(machine))
            throw new IllegalArgumentException("Not an isolated native machine");
    }
    public void tick() {
        advanced = false;
        if (machine.isRemote() || IvMachineScope.addConcurrent(logic)) return;
        if (logic instanceof Dt3Logic dt3) dt3.beginIvTick();
        if (!recipeMachine.isRecipeLogicAvailable() || !recipeMachine.hasProxies()) {
            invalidateRuntime();
            var summary = access.iv$summary();
            summary.putLong("eut", 0);
            summary.putBoolean("available", false);
            storeReasons(summary, List.of(nativeDetail("loading")));
            access.iv$publish(summary, "gtl_enhancedcore.diagnostic.iv_native_loading", logic.getLastRecipe(),
                    logic.getProgress(), logic.getDuration(), logic.isWorkingEnabled()
                            ? RecipeLogic.Status.WAITING : RecipeLogic.Status.SUSPEND);
            return;
        }
        try {
            boolean legacyPaid = !access.iv$managed() && logic.getLastRecipe() != null && logic.getDuration() > 0;
            if (!idlePolling.shouldRun(machine.getOffsetTimer(), !legacyPaid && allOrdersEmpty(), logic.isWorkingEnabled())) return;
            tickOrders();
        }
        catch (RuntimeException failure) {
            idlePolling.reset();
            fault = true; logic.setWorkingEnabled(false);
            var summary = access.iv$summary();
            storeReasons(summary, List.of(nativeDetail("fault", failure.getClass().getSimpleName())));
            access.iv$publish(summary, "gtl_enhancedcore.diagnostic.iv_failure", null, 0, 0, RecipeLogic.Status.SUSPEND);
            machine.markDirty(); IvTaskLog.error(null, null, "NATIVE_MACHINE_TICK", failure);
        } finally { checks = ParallelSignals.NONE; }
    }
    public void invalidateRuntime() {
        idlePolling.reset();
        clearDiagnostics();
        rejectionDetails.trim(16);
        ComputationNetwork.forget(machine);
    }
    /** Mode/load changes clear only polling; ordinary native execution keeps its own runtime state. */
    public void resetIdlePolling() { idlePolling.reset(); }
    private boolean allOrdersEmpty() {
        var parts = chemical == null ? machine.getParts() : IvExoticChemical.parts(chemical);
        boolean found = false;
        for (int index = 0; index < parts.size(); index++) {
            var part = parts.get(index);
            if (!IvBuffers.compatible(part)) continue;
            found = true;
            var state = IvBuffers.state(part);
            if (state == null || !state.jobs.isEmpty()) return false;
        }
        return found;
    }
    /** Keep energy, computation and output transactions on the normal order execution path. */
    public boolean accelerateTick() {
        advanced = false;
        tick();
        return advanced;
    }
    private void clearDiagnostics() {
        message = ""; advanced = false; currentEUt = 0; currentGridEUt = BigInteger.ZERO;
        rejectionDetails.clear(); machineDetails.clear();
    }
    private static Component nativeDetail(String key, Object... arguments) {
        return Component.translatable("gtl_enhancedcore.diagnostic.iv_native_" + key, arguments);
    }
    private static Component resultDetail(GTRecipe.ActionResult result, String fallback) {
        try {
            if (result.reason() != null) {
                var reason = result.reason().get();
                if (reason != null) return reason;
            }
        } catch (RuntimeException invalid) { return Component.translatable(fallback); }
        return Component.translatable(fallback);
    }
    private Component dataDetail(IvJob job) {
        if (machine.getDefinition().getId().toString().equals("gtceu:suprachronal_assembly_line")
                && machine instanceof IRecipeCapabilityMachine capabilities) {
            var researchIds = new ArrayList<String>();
            boolean research = false;
            for (var condition : job.recipe.conditions) if (condition instanceof ResearchCondition required) {
                research = true;
                for (var entry : required.data) if (researchIds.size() < 8) researchIds.add(entry.getResearchId());
            }
            if (research) {
                String required = researchIds.isEmpty() ? job.recipe.id.toString() : String.join(", ", researchIds);
                if (capabilities.getDataAccessHatch() == null) {
                    if (machine.getParts().stream().anyMatch(IDataAccessHatch.class::isInstance)) return nativeDetail("loading");
                    return nativeDetail("research_hatch", required);
                }
                return nativeDetail("research_missing", required);
            }
        }
        return nativeDetail("data", job.recipe.id.toString());
    }
    private Component modifierDetail(GTRecipe recipe) {
        if ((machine.getDefinition().getId().toString().equals("gtceu:advanced_vacuum_drying_furnace")
                || machine.getDefinition().getId().toString().equals("gtceu:mega_alloy_blast_smelter")
                   && recipe.recipeType == com.gregtechceu.gtceu.common.data.GCyMRecipeTypes.ALLOY_BLAST_RECIPES)
                && recipe.data.contains("ebf_temp") && machine instanceof CoilWorkableElectricMultiblockMachine coil) {
            int required = recipe.data.getInt("ebf_temp");
            long available = (long)coil.getCoilType().getCoilTemperature() + 100L * Math.max(0, ((WorkableElectricMultiblockMachine) machine).getTier() - 2);
            if (required > available) return nativeDetail("temperature", required, available);
        }
        return nativeDetail("modifier", recipe.id.toString());
    }
    private static void validateNativeJob(IvJob job) {
        job.validateAccounting();
        if (job.nativeRecipe != null && job.nativeRecipe.data.getBoolean("duration_is_total_cwu"))
            job.nativeComputation.completed(ComputationAmounts.total(job.nativeRecipe));
        if (job.active() && (job.nativeRecipe == null || job.duration < 1 || job.elapsed < 0 || job.elapsed >= job.duration
                || job.nativeCapacity < 0 || job.energyLeft.signum() < 0 || job.energyLeft.compareTo(job.energyTotal) > 0))
            throw new IllegalStateException("Invalid native committed batch snapshot");
        if (job.done() && job.pendingOperations == 0
                && Math.addExact(job.deliveredOperations, job.cancelledOperations) != job.totalOperations)
            throw new IllegalStateException("Undelivered native order cannot retire");
    }
    private static void storeReasons(CompoundTag summary, List<Component> reasons) {
        var encoded = new ListTag();
        var unique = new LinkedHashSet<String>();
        for (var reason : reasons) {
            if (encoded.size() >= 8) break;
            String json = Component.Serializer.toJson(reason);
            if (unique.add(json)) encoded.add(StringTag.valueOf(json));
        }
        summary.put("reasons", encoded);
    }
    private long overclockVoltage() {
        return machine instanceof WorkableElectricMultiblockMachine electric ? electric.getOverclockVoltage() : 0;
    }
    private long inputPower() {
        if (logic instanceof Dt3Logic dt3) return dt3.inputRate();
        if (!(machine instanceof WorkableElectricMultiblockMachine)) return 0;
        if (com.gtl.enhancedcore.common.machine.galaxy.GalaxyLinks.active((WorkableElectricMultiblockMachine) machine)) return Long.MAX_VALUE;
        if (GridEnergyInputs.find((WorkableElectricMultiblockMachine) machine) != null) return Long.MAX_VALUE;
        var sources = new ArrayList<IvNativeRecoveryState.PowerInput>();
        for (var energy : GridEnergyInputs.energyInputs((WorkableElectricMultiblockMachine) machine))
            sources.add(new IvNativeRecoveryState.PowerInput(Math.max(0, energy.getInputVoltage()),
                    Math.max(0, energy.getInputAmperage())));
        return IvNativeRecoveryState.inputPower(sources);
    }
    private boolean powerReady(Ref ref, BigInteger payment, IWirelessNetworkEnergyHandler wireless, long availablePower) {
        if (logic instanceof Dt3Logic dt3 && wireless == null) {
            checks.supply(ref.job, payment, null, availablePower, -1, "furnace");
            if (dt3.canPayIv(ref.job.recipe, payment.longValueExact())) return true;
            waiting(ref, "gtl_enhancedcore.diagnostic.power");
            return false;
        }
        if (!(machine instanceof WorkableElectricMultiblockMachine)) return payment.signum() == 0;
        checks.beforeGuard();
        boolean permitted = GridGuard.ready(machine, wireless, payment);
        checks.guard(ref.job);
        if (!permitted) {
            checks.supply(ref.job, payment, null, -1, -1, wireless == null ? "grid" : "wireless");
            checks.special(ref.job, "reserve");
            waiting(ref, "gtl_enhancedcore.diagnostic.power");
            return false;
        }
        if (wireless != null) {
            if (!wireless.isOnline()) {
                checks.special(ref.job, "offline");
                waiting(ref, "gtl_enhancedcore.diagnostic.power", nativeDetail("wireless_offline"));
                return false;
            }
            var available = wireless.getMaxAvailableEnergy();
            checks.supply(ref.job, payment, available, -1, -1, "wireless");
            if (available.compareTo(payment) < 0) {
                waiting(ref, "gtl_enhancedcore.diagnostic.power", nativeDetail("wireless_energy", payment.toString(), available.toString()));
                return false;
            }
        } else {
            var grid = GridEnergyInputs.find((WorkableElectricMultiblockMachine) machine);
            if (grid != null && grid.gridEnergyUnboundedPower()) {
                var available = grid.gridEnergyAvailable();
                checks.supply(ref.job, payment, available, -1, -1, "grid");
                if (available.compareTo(payment) >= 0) return true;
                waiting(ref, "gtl_enhancedcore.diagnostic.power", MachineDiagnostics.power((WorkableElectricMultiblockMachine) machine, payment.longValueExact()));
                return false;
            }
            long stored = GridEnergyInputs.stored((WorkableElectricMultiblockMachine) machine);
            checks.supply(ref.job, payment, null, availablePower, stored, "local");
            if (!IvNativeRecoveryState.canPay(payment, availablePower, stored)) {
                waiting(ref, "gtl_enhancedcore.diagnostic.power", GridEnergyInputs.find((WorkableElectricMultiblockMachine) machine) == null
                        ? nativeDetail("power", payment.toString(), availablePower, stored)
                        : MachineDiagnostics.power((WorkableElectricMultiblockMachine) machine, payment.longValueExact()));
                return false;
            }
        }
        return true;
    }
    private void tickOrders() {
        if (fault && !logic.isWorkingEnabled()) return;
        fault = false; clearDiagnostics();
        // Do not adopt a legacy, already-paid recipe as a new order.
        if (!access.iv$managed() && logic.getLastRecipe() != null && logic.getDuration() > 0) {
            logic.setWorkingEnabled(false);
            var summary = new CompoundTag();
            storeReasons(summary, List.of(Component.translatable("gtl_enhancedcore.diagnostic.iv_legacy")));
            access.iv$publish(summary, "gtl_enhancedcore.diagnostic.iv_legacy",
                    logic.getLastRecipe(), logic.getProgress(), logic.getDuration(), RecipeLogic.Status.SUSPEND);
            return;
        }
        if (!access.iv$managed()) { access.iv$managed(true); machine.markDirty(); }
        var all = new ArrayList<Ref>();
        List<Ref> pending = new ArrayList<>();
        int buffers = 0;
        var unitBuffers = chemical == null ? IvBuffers.collect(machine) : IvExoticChemical.buffers(chemical);
        checks = ParallelSignals.begin(machine, true, logic instanceof Dt3Logic, chemical != null, true);
        for (var buffer : unitBuffers) {
            buffers++;
            if (!IvBuffers.bind(buffer, machine)) {
                var state = IvBuffers.state(buffer);
                String reason = state == null || state.message.isEmpty() ? "gtl_enhancedcore.diagnostic.iv_exclusive" : state.message;
                if (message.isEmpty()) message = reason;
                machineDetails.add(Component.translatable(reason));
                continue;
            }
            var jobs = IvBuffers.jobs(buffer);
            all.ensureCapacity(all.size() + jobs.size());
            for (var job : jobs) {
                if (checks == ParallelSignals.NONE)
                    checks = ParallelSignals.begin(machine, true, logic instanceof Dt3Logic, chemical != null, false);
                checks.track(buffer, job);
                var ref = new Ref(buffer, job);
                if (!job.halted && (job.active() || !job.nativeAccountingChecked)) validateOrHalt(ref);
                if (!job.halted) {
                    if (!job.pending.isEmpty()) pending.add(ref);
                    else if (job.pendingOperations > 0) acknowledgeDelivery(ref);
                }
                all.add(ref);
            }
        }
        if (buffers == 0) {
            message = "gtl_enhancedcore.diagnostic.iv_native_buffer";
            machineDetails.add(nativeDetail("buffer"));
        }
        for (var ref : IvWorkBudget.deliveries(pending, deliverySelector, ref -> ref.job.id)) {
            if (validateOrHalt(ref)) flush(ref);
        }
        all.removeIf(ref -> {
            if (ref.job.halted || !ref.job.done() || !validateOrHalt(ref)) return false;
            ParallelEvents.retired(machine, ref.job);
            checks.retired(ref.job);
            IvBuffers.state(ref.buffer).removeJob(ref.job); ref.buffer.markDirty();
            IvTaskLog.event(ref.buffer, ref.job, "RETIRE", "FULLY_DELIVERED",
                    "totalOperations", ref.job.totalOperations, "deliveredOperations", ref.job.deliveredOperations,
                    "cancelledOperations", ref.job.cancelledOperations);
            return true;
        });
        if (logic.isWorkingEnabled()) {
            var stop = logic instanceof Dt3Logic && machine instanceof ISuspendableMachine s ? s : null;
            boolean stopAfterBatch = chemical != null && chemical.getSuspendAfterFinish()
                    || stop != null && stop.gtlcore$isSuspendAfterFinish();
            if (!stopAfterBatch) start(all);
            advance(all);
            if (stopAfterBatch && all.stream().noneMatch(ref -> ref.job.active() && !ref.job.halted)) {
                if (stop != null) stop.gtlcore$setSuspendAfterFinish(false);
                else chemical.setSuspendAfterFinish(false);
                logic.setWorkingEnabled(false);
            }
        }
        if (all.stream().noneMatch(ref -> !ref.job.halted && (ref.job.active() || ref.job.remaining > 0)))
            ComputationNetwork.forget(machine);
        ParallelEvents.cycle(machine, all.size(), logic.isWorkingEnabled());
        checks.publishing(all.size(), logic.isWorkingEnabled(), currentGridEUt);
        publish(all);
    }
    private boolean validateOrHalt(Ref ref) {
        var job = ref.job;
        try {
            validateNativeJob(job);
            job.nativeAccountingChecked = true;
            return true;
        } catch (RuntimeException failure) {
            job.halted = true;
            waiting(ref, "gtl_enhancedcore.diagnostic.iv_failure", nativeDetail("fault", failure.getClass().getSimpleName()));
            ref.buffer.markDirty();
            IvTaskLog.error(ref.buffer, job, "NATIVE_ACCOUNTING", failure);
            return false;
        }
    }
    private IWirelessNetworkEnergyHandler wireless() {
        if (!(machine instanceof WorkableElectricMultiblockMachine)) return null;
        var galaxy = com.gtl.enhancedcore.common.machine.galaxy.GalaxyWirelessEnergyHandler.forMachine((WorkableElectricMultiblockMachine) machine);
        if (galaxy != null) return galaxy;
        return (chemical != null || IvMachineScope.batching(machine)) && machine instanceof IWirelessElectricMultiblockMachine wireless
                ? wireless.getWirelessNetworkEnergyHandler() : null;
    }
    private boolean lockAllows(Ref ref) {
        var job = ref.job;
        if (logic instanceof org.gtlcore.gtlcore.api.machine.trait.ILockRecipe lock && lock.isLock() && lock.getLockRecipe() != null
                && (!lock.getLockRecipe().id.equals(job.recipe.id) || lock.getLockRecipe().recipeType != job.recipe.recipeType)) {
            waiting(ref, "gtl_enhancedcore.diagnostic.iv_lock"); return false;
        }
        return true;
    }
    private boolean allowed(Ref ref) {
        var job = ref.job;
        if (logic instanceof com.gtl.enhancedcore.mixin.gtlcore.IvNativeAddMultipleAccessor add
                && add.iv$addBeforeWorking() != null && !add.iv$addBeforeWorking().test(machine)) {
            waiting(ref, "gtl_enhancedcore.diagnostic.conditions", nativeDetail("startup", job.recipe.id.toString()));
            return false;
        }
        if (!lockAllows(ref)) return false;
        if (machine instanceof Dt3Machine forge && !forge.beforeWorking(job.recipe)) {
            waiting(ref, "gtl_enhancedcore.dt3.temperature",
                    nativeDetail("temperature", job.recipe.data.getInt("ebf_temp"), forge.maximumHeat()));
            return false;
        }
        if (chemical != null) {
            var reason = IvExoticChemical.rejection(chemical, job);
            if (reason != null) { waiting(ref, "gtl_enhancedcore.diagnostic.conditions", reason); return false; }
        }
        if (chemical == null && !(logic instanceof Dt3Logic) && machine instanceof WorkableElectricMultiblockMachine && IGTRecipe.of(job.recipe).getEuTier() > ((WorkableElectricMultiblockMachine) machine).getTier()) {
            waiting(ref, "gtl_enhancedcore.diagnostic.voltage", nativeDetail("voltage", IGTRecipe.of(job.recipe).getEuTier(), ((WorkableElectricMultiblockMachine) machine).getTier()));
            return false;
        }
        var conditions = job.recipe.checkConditions(logic);
        if (!conditions.isSuccess()) {
            waiting(ref, "gtl_enhancedcore.diagnostic.conditions", resultDetail(conditions, "gtl_enhancedcore.diagnostic.conditions"));
            return false;
        }
        if (logic instanceof MultipleRecipesLogic multiple && multiple.getDataCheck() != null
                && !multiple.getDataCheck().test(job.recipe.data, machine)) {
            Component detail = nativeDetail("data", job.recipe.id.toString());
            if (job.recipe.data.contains("ebf_temp") && machine instanceof CoilWorkableElectricMultiblockMachine coil) {
                long available = (long)coil.getCoilType().getCoilTemperature() + 100L * Math.max(0, ((WorkableElectricMultiblockMachine) machine).getTier() - 2);
                if (job.recipe.data.getInt("ebf_temp") > available)
                    detail = nativeDetail("temperature", job.recipe.data.getInt("ebf_temp"), available);
            }
            waiting(ref, "gtl_enhancedcore.diagnostic.conditions", detail); return false;
        }
        if (logic instanceof com.gtl.enhancedcore.mixin.gtceu.IvNativeMutableAccessor mutable
                && mutable.iv$recipeCheck() != null && !mutable.iv$recipeCheck().test(job.recipe, machine)) {
            waiting(ref, "gtl_enhancedcore.diagnostic.conditions", dataDetail(job)); return false;
        }
        if (logic instanceof com.gtl.enhancedcore.mixin.gtlcore.IvNativeAddMultipleAccessor add
                && add.iv$addRecipeCheck() != null && !add.iv$addRecipeCheck().test(job.recipe, machine)) {
            Component detail = dataDetail(job);
            if (job.recipe.data.contains("ebf_temp") && machine instanceof
                    com.gtladd.gtladditions.api.machine.multiblock.GTLAddCoilWorkableElectricMultipleRecipesMultiblockMachine coil) {
                long available = (long)coil.getCoilType().getCoilTemperature()
                        + 100L * Math.max(0, ((WorkableElectricMultiblockMachine) machine).getTier() - 2);
                if (job.recipe.data.getInt("ebf_temp") > available)
                    detail = nativeDetail("temperature", job.recipe.data.getInt("ebf_temp"), available);
            }
            waiting(ref, "gtl_enhancedcore.diagnostic.conditions", detail); return false;
        }
        return true;
    }
    /** One live IV order per recipe type. Keep the hatch's P-1 extra shares in one common pool. */
    private void startFurnaces(List<Ref> all, Dt3Logic dt3) {
        if (all.isEmpty()) return;
        int extras = IvMachineScope.parallel(machine) - 1;
        long forgePool = 3L + extras;
        int occupied = 0;
        for (var ref : all) {
            var job = ref.job;
            if (!job.active()) continue;
            int lane = Dt3Machine.laneFor(job.recipe);
            if (lane >= 0) occupied |= 1 << lane;
            extras = (int) Math.max(0, extras - Math.max(0, job.nativeCapacity - 1));
        }
        int freeLanes = 3 - Integer.bitCount(occupied);
        checks.limits(forgePool, 3, freeLanes + (long) extras, freeLanes, forgePool - freeLanes - extras);
        if (occupied == 7) return;
        var candidates = new ArrayList<Ref>();
        int first = dt3.firstFurnace();
        for (int n = 0; n < 3; n++) {
            int lane = (first + n) % 3;
            if ((occupied & 1 << lane) != 0) continue;
            candidates.clear();
            for (var ref : all) {
                var job = ref.job;
                if (!job.halted && !job.active() && job.remaining > 0 && job.pending.isEmpty()
                        && Dt3Machine.laneFor(job.recipe) == lane && allowed(ref)) candidates.add(ref);
            }
            if (candidates.isEmpty()) continue;
            var ref = furnaces.get(lane).select(candidates, 1, r -> r.job.id).iterator().next();
            checks.furnace(ref.job, lane, 1L + extras);
            prepare(ref, 1L + extras, 0, ref.job.id.toString());
            if (ref.job.active()) extras -= Math.toIntExact(ref.job.nativeCapacity - 1);
        }
    }

    private void start(List<Ref> all) {
        if (logic instanceof Dt3Logic dt3) {
            startFurnaces(all, dt3);
            return;
        }
        long budget = parallelBudget();
        int slots = IvMachineScope.activeThreads(machine);
        int totalSlots = slots;
        long pool = budget, occupied = 0;
        for (var ref : all) if (ref.job.active() && !ref.job.halted) {
            budget = Math.max(0, budget - ref.job.nativeCapacity);
            occupied = checks.occupied(occupied, ref.job.nativeCapacity);
            slots--;
        }
        checks.limits(pool, totalSlots, budget, slots, occupied);
        if (slots <= 0) {
            int threads = IvMachineScope.threads(machine);
            var detail = nativeDetail("threads", threads - slots, threads);
            for (var ref : all) if (!ref.job.halted && !ref.job.active() && ref.job.remaining > 0 && ref.job.pending.isEmpty())
                waiting(ref, "gtl_enhancedcore.diagnostic.iv_parallel", detail);
            return;
        }
        var ready = new ArrayList<Ref>();
        for (var ref : all) {
            var job = ref.job;
            if (!job.halted && !job.active() && job.pending.isEmpty() && job.remaining > 0) {
                checks.candidate(job);
                if (allowed(ref)) ready.add(ref);
            }
        }
        // Background requests enter only after all runnable player orders have first choice.
        if (ready.stream().anyMatch(r -> r.job.producer == null)) ready.removeIf(r -> checks.filter(r.job, r.job.producer != null, true));
        ready.removeIf(r -> checks.filter(r.job, !StockControl.allowStart(r.buffer, r.job), false));
        if (ready.isEmpty()) return;
        var selected = selector.select(ready, slots, ref -> ref.job.id);
        var chosen = new ArrayList<>(selected);
        int scheduledSlots = IvMachineScope.threads(machine) - slots + chosen.size();
        if (chosen.size() < ready.size()) {
            var detail = nativeDetail("threads", scheduledSlots, IvMachineScope.threads(machine));
            for (var ref : ready) if (!selected.contains(ref)) waiting(ref, "gtl_enhancedcore.diagnostic.iv_parallel", detail);
        }
        long[] wants = new long[chosen.size()];
        long[] freeParallel = new long[chosen.size()];
        for (int i = 0; i < wants.length; i++) {
            var ref = chosen.get(i);
            var virtual = IvBuffers.availableVirtual(ref.buffer, ref.job);
            if (chemical != null ? IvExoticChemical.unmetered(chemical, ref.job.recipe)
                    : IvMachineScope.unmeteredBatch(machine, ref.job.recipe)) {
                freeParallel[i] = IvRecipeInputs.maxParallel(ref.job.recipe.inputs, ref.job.inventory, virtual, ref.job.remaining,
                        checks.matching(ref.job, ref.job.remaining, true));
                checks.matched(ref.job, freeParallel[i], true);
            } else {
                long cap = chemical != null ? budget : checks == ParallelSignals.NONE
                        ? IvNativeCapacity.candidateCapacity(machine, ref.job.recipe, budget)
                        : IvNativeCapacity.candidateCapacity(machine, ref.job.recipe, budget, checks, ref.job);
                long limit = Math.min(cap, ref.job.remaining);
                wants[i] = IvRecipeInputs.maxParallel(ref.job.recipe.inputs, ref.job.inventory, virtual, limit,
                        checks.matching(ref.job, limit, false));
                checks.matched(ref.job, wants[i], false);
            }
            if (wants[i] == 0 && freeParallel[i] == 0)
                waiting(ref, budget == 0 ? "gtl_enhancedcore.diagnostic.iv_parallel" : "gtl_enhancedcore.diagnostic.iv_catalyst");
        }
        long[] grants = FairBudget.divide(budget, wants, 0);
        String cycle = UUID.randomUUID().toString();
        for (int i = 0; i < grants.length; i++) {
            var ref = chosen.get(i);
            checks.allocation(ref.job, wants[i], grants[i], freeParallel[i]);
            if (!lockAllows(ref)) continue;
            if (freeParallel[i] > 0) prepare(ref, freeParallel[i], 0, cycle);
            else if (grants[i] > 0) prepare(ref, grants[i], grants[i], cycle);
            if (ref.job.active() && !ref.job.halted
                    && logic instanceof org.gtlcore.gtlcore.api.machine.trait.ILockRecipe lock
                    && lock.isLock() && lock.getLockRecipe() == null) {
                lock.setLock(true); lock.setLockRecipe(ref.job.recipe); machine.markDirty();
            }
        }
    }
    private long parallelBudget() {
        return chemical == null ? IvMachineScope.budget(machine) : chemical.getParallelLimit();
    }
    private double multiplier(MultipleRecipesLogic multiple) {
        return ((com.gtl.enhancedcore.mixin.gtlcore.IvNativeMultipleAccessor)multiple).iv$euMultiplier();
    }
    private double multiplier() {
        return logic instanceof MultipleRecipesLogic multiple ? multiplier(multiple)
                : ((com.gtl.enhancedcore.mixin.gtceu.IvNativeMutableAccessor)logic).iv$euMultiplier();
    }
    private long batchEUt(GTRecipe recipe) {
        return logic instanceof com.gtl.enhancedcore.mixin.gtceu.IvNativeMutableAccessor mutable
                ? mutable.iv$recipeEUt(recipe) : RecipeHelper.getInputEUt(recipe);
    }
    private void prepare(Ref ref, long granted, long capacity, String cycle) {
        var job = ref.job;
        try {
            checks.preparing(job);
            var virtual = IvBuffers.availableVirtual(ref.buffer, job);
            GTRecipe scaled;
            GTRecipe timing;
            var wireless = wireless();
            if (wireless != null && !wireless.isOnline()) {
                checks.special(job, "offline");
                waiting(ref, "gtl_enhancedcore.diagnostic.power", nativeDetail("wireless_offline"));
                return;
            }
            BigInteger wirelessEUt = BigInteger.ZERO;
            BigInteger wirelessTotal = null;
            long parallel;
            // Research duration is paid work, not a fixed-energy batch window.
            if (logic instanceof Dt3Logic dt3) {
                var plan = dt3.prepareIv(job, virtual, Math.toIntExact(granted - 1), wireless);
                if (plan == null) {
                    waiting(ref, IvRecipeInputs.plan(job.recipe, job.inventory, virtual, 1) == null
                            ? "gtl_enhancedcore.diagnostic.iv_catalyst" : "gtl_enhancedcore.diagnostic.power");
                    return;
                }
                timing = scaled = plan.recipe();
                if (wireless != null) wirelessEUt = BigInteger.valueOf(plan.eut());
                parallel = plan.copies();
                capacity = plan.shares();
            } else if ((chemical != null || IvMachineScope.batching(machine)) && !job.recipe.data.getBoolean("duration_is_total_cwu")) {
                parallel = granted;
                GTRecipe scaleSource = job.recipe;
                if (wireless != null) {
                    scaleSource = scaleSource.copy(); scaleSource.data = scaleSource.data.copy();
                    scaleSource.tickInputs.remove(EURecipeCapability.CAP);
                }
                if (wireless != null) {
                    var powerLimit = wireless.getMaxAvailableEnergy();
                    var operationCost = BigDecimal.valueOf(job.recipe.duration * multiplier())
                            .multiply(BigDecimal.valueOf(batchEUt(job.recipe)));
                    if (chemical != null && operationCost.signum() > 0) {
                        parallel = new BigDecimal(powerLimit).divide(operationCost, 0, RoundingMode.FLOOR)
                                .min(BigDecimal.valueOf(parallel)).longValueExact();
                        if (parallel < 1) { waiting(ref, "gtl_enhancedcore.diagnostic.power"); return; }
                        if (parallel < granted) checks.clipped(job, false);
                        if (capacity != 0) capacity = parallel;
                    }
                    BigInteger cost = operationCost.multiply(BigDecimal.valueOf(parallel)).toBigInteger();
                    if (powerLimit.compareTo(cost) < 0) {
                        waiting(ref, "gtl_enhancedcore.diagnostic.power"); return;
                    }
                    scaled = RecipeCalculationHelper.INSTANCE.multipleRecipe(scaleSource, parallel);
                    int minimumTicks = chemical == null ? 20 : chemical.getUnitMachine().getLimitedDuration();
                    var plan = com.gtl.enhancedcore.common.recipe.GalaxyBatchAccounting.plan(cost, minimumTicks, powerLimit.max(BigInteger.ONE));
                    if (plan == null) return;
                    wirelessEUt = plan.eut(); wirelessTotal = cost;
                    timing = scaled.copy(); timing.duration = plan.duration(); timing.tickInputs.remove(EURecipeCapability.CAP);
                } else {
                    long power = overclockVoltage();
                    if (power <= 0) {
                        waiting(ref, "gtl_enhancedcore.diagnostic.power", nativeDetail("power", batchEUt(job.recipe), inputPower(), 0));
                        return;
                    }
                    double baseCost = logic instanceof MultipleRecipesLogic
                            ? ((com.gtl.enhancedcore.mixin.gtlcore.IvNativeMultipleAccessor)logic).iv$totalEu(job.recipe)
                            : batchEUt(job.recipe) * (double)job.recipe.duration;
                    double operationCost = baseCost * multiplier();
                    if (!Double.isFinite(operationCost) || operationCost < 0)
                        throw new ArithmeticException("Invalid native operation cost");
                    // A long order can exceed the native int-duration window.
                    // Keep its remaining stock queued and admit the largest payable
                    // time window instead of halting the entire order.
                    if (operationCost > 0) {
                        long representable = BigDecimal.valueOf(power).multiply(BigDecimal.valueOf(Integer.MAX_VALUE - 64L))
                                .divide(BigDecimal.valueOf(operationCost), 0, RoundingMode.FLOOR)
                                .min(BigDecimal.valueOf(Long.MAX_VALUE)).longValueExact();
                        parallel = Math.min(parallel, representable);
                        if (parallel < granted) checks.clipped(job, true);
                        if (parallel == 0) { waiting(ref, "gtl_enhancedcore.diagnostic.power"); return; }
                        if (capacity != 0) capacity = parallel;
                    }
                    double cost = operationCost * parallel;
                    scaled = RecipeCalculationHelper.INSTANCE.multipleRecipe(scaleSource, parallel);
                    timing = RecipeCalculationHelper.INSTANCE.buildNormalRecipe(List.of(), List.of(), cost, power, 20);
                }
            } else {
                var context = new IvNativeMatchContext(machine, job.inventory, virtual, job.remaining, granted);
                scaled = context.prepare(job.recipe);
                if (scaled == null) {
                    checks.special(job, "modifier");
                    waiting(ref, "gtl_enhancedcore.diagnostic.conditions",
                            context.rejection() == null ? modifierDetail(job.recipe) : context.rejection());
                    return;
                }
                parallel = Math.max(1, IGTRecipe.of(scaled).getRealParallels());
                capacity = context.reserved();
                if (capacity > granted || parallel > job.remaining) throw new IllegalStateException("Native modifier exceeded reserved capacity");
                timing = scaled;
                if (wireless != null) wirelessEUt = BigInteger.valueOf(Math.max(0, RecipeHelper.getInputEUt(timing)));
                if (wireless != null && com.gtl.enhancedcore.common.machine.galaxy.GalaxyLinks.active((WorkableElectricMultiblockMachine) machine)
                        && !scaled.data.getBoolean("duration_is_total_cwu")) {
                    // Keep the native modifier's voltage, duration and machine conditions, then
                    // repeat whole admitted groups with EU outside the long recipe capability.
                    long maximum = Math.min(granted / Math.max(1, capacity), job.remaining / parallel);
                    if (wirelessEUt.signum() > 0) maximum = wireless.getMaxAvailableEnergy().divide(wirelessEUt)
                            .min(BigInteger.valueOf(maximum)).longValueExact();
                    final GTRecipe base = scaled;
                    long repeats = com.gtl.enhancedcore.common.recipe.BoundedRecipeAdmission.maximum(maximum, n -> {
                        try {
                            GTRecipe candidate = repeatStellarRecipe(base, n);
                            IvRecipeInputs.outputs(candidate.outputs); // Reject overflowing item/fluid output totals.
                            return IvRecipeInputs.plan(candidate, job.inventory, virtual, 1) != null
                                    && candidate.matchTickRecipe(machine).isSuccess();
                        } catch (ArithmeticException overflow) { return false; }
                    });
                    if (repeats == 0) { waiting(ref, "gtl_enhancedcore.diagnostic.power"); return; }
                    if (repeats > 1) {
                        scaled = repeatStellarRecipe(base, repeats); timing = scaled;
                        parallel = Math.multiplyExact(parallel, repeats);
                        capacity = Math.multiplyExact(capacity, repeats);
                        wirelessEUt = wirelessEUt.multiply(BigInteger.valueOf(repeats));
                    }
                    wirelessTotal = wirelessEUt.multiply(BigInteger.valueOf(timing.duration));
                    if (com.gtl.enhancedcore.common.recipe.GalaxyNativeRecipePreparation.energyOnly(scaled)) {
                        // A live stellar source supplies the same total EU through a wider
                        // power window even when no Omega hatch enables native batch mode.
                        var plan = com.gtl.enhancedcore.common.recipe.GalaxyBatchAccounting.plan(wirelessTotal,
                                com.gtl.enhancedcore.common.recipe.GalaxyNativeRecipePreparation.minimumDuration(scaled),
                                wireless.getMaxAvailableEnergy().max(BigInteger.ONE));
                        if (plan == null) { waiting(ref, "gtl_enhancedcore.diagnostic.power"); return; }
                        timing = scaled.copy(); timing.duration = plan.duration();
                        wirelessEUt = plan.eut();
                    }
                }
            }
            checks.modified(job, parallel, capacity);
            if (IvRecipeInputs.plan(scaled, job.inventory, virtual, 1) == null) {
                waiting(ref, "gtl_enhancedcore.diagnostic.iv_catalyst"); return;
            }
            var conditions = scaled.checkConditions(logic);
            if (!conditions.isSuccess()) {
                waiting(ref, "gtl_enhancedcore.diagnostic.conditions", resultDetail(conditions, "gtl_enhancedcore.diagnostic.conditions"));
                return;
            }
            long eut = wireless == null ? RecipeHelper.getInputEUt(timing) : 0;
            if (eut < 0 || timing.duration < 1) throw new IllegalStateException("Invalid native timing");
            // Keep the actual modified recipe for upstream lifecycle callbacks, including
            // fusion heat/color and recipe-dependent machine logic. Native tick IO gets
            // a separate view: the order ledger alone pays EU and ordinary inputs/outputs.
            GTRecipe committed = scaled.copy(); committed.duration = timing.duration;
            GTRecipe tick = IvNativeRecipeContext.tickRecipe(committed);
            boolean research = tick.data.getBoolean("duration_is_total_cwu");
            if (research && ComputationRecipes.required(tick.tickInputs.getOrDefault(CWURecipeCapability.CAP, List.of())) <= 0)
                throw new IllegalArgumentException("Native research requires positive tick computation");
            GTRecipe.ActionResult tickMatch;
            try (var context = IvComputationContext.begin(job, logic, tick);
                 var scope = ComputationRecipes.begin(machine, tick)) {
                tickMatch = tick.matchTickRecipe(recipeMachine);
            }
            if (!tickMatch.isSuccess()) {
                waiting(ref, "gtl_enhancedcore.diagnostic.conditions", resultDetail(tickMatch, "gtl_enhancedcore.diagnostic.conditions"));
                return;
            }
            BigInteger firstPayment = wireless == null ? BigInteger.valueOf(eut) : wirelessEUt;
            if (!powerReady(ref, firstPayment, wireless, inputPower())) return;
            GTRecipeSerializer.CODEC.encodeStart(NbtOps.INSTANCE, committed).getOrThrow(false, ignored -> {});
            try (var callback = access.iv$recipeContext(scaled, job.recipe, 0, timing.duration)) {
                if (!recipeMachine.beforeWorking(scaled)) {
                    checks.special(job, "start");
                    waiting(ref, "gtl_enhancedcore.diagnostic.conditions", nativeDetail("startup", job.recipe.id.toString()));
                    return;
                }
            }
            GTRecipe outputs = IParallelLogic.getRecipeOutputChance(recipeMachine, scaled);
            GTRecipe inputRoll = scaled.copy(); inputRoll.outputs.clear();
            RecipeExtensionCopier.copy(scaled, inputRoll);
            scaled.inputs.forEach((cap, contents) -> {
                var consumed = contents.stream().filter(content -> content.chance > 0).toList();
                if (!consumed.isEmpty()) inputRoll.outputs.put(cap, consumed);
            });
            var consumed = IvRecipeInputs.plan(IParallelLogic.getRecipeOutputChance(recipeMachine, inputRoll).outputs, job.inventory, Map.of(), 1);
            if (consumed == null) throw new IllegalStateException("Native input commit changed");
            if (chemical != null) IvExoticChemical.boost(chemical, outputs, parallel);
            var produced = IvRecipeInputs.outputs(outputs.outputs);
            BigInteger totalEnergy = research ? firstPayment : wirelessTotal != null ? wirelessTotal
                    : firstPayment.multiply(BigInteger.valueOf(timing.duration));
            IvRecipeInputs.subtract(job.inventory, consumed);
            checks.paidInputs(job);
            ProductionMeter.consumed(machine, job, consumed);
            job.completion.putAll(produced); job.remaining -= parallel; job.parallel = parallel;
            if (job.trace != null) job.trace.started();
            job.waitingDetail = null;
            job.nativeRecipe = committed; job.nativeWireless = wireless != null; job.nativeWirelessEUt = wirelessEUt;
            job.nativeCapacity = capacity;
            job.nativeComputation.reset();
            job.eut = eut; job.duration = timing.duration; job.elapsed = 0;
            job.energyTotal = totalEnergy;
            job.energyLeft = job.energyTotal; job.supplyPower = Math.max(0, overclockVoltage());
            job.cycle = cycle; job.error = ""; job.validateAccounting();
            checks.started(job);
            ParallelEvents.started(machine, job);
            ref.buffer.markDirty();
            IvTaskLog.event(ref.buffer, job, "NATIVE_START", "COMMITTED",
                    "parallel", parallel, "capacity", capacity, "remaining", job.remaining, "eut", eut, "duration", job.duration,
                    "wireless", job.nativeWireless, "energy", job.energyTotal.toString(),
                    "consumed", IvTaskLog.stockField(consumed), "completion", IvTaskLog.stockField(produced));
        } catch (RuntimeException failure) {
            job.halted = true; job.error = "gtl_enhancedcore.diagnostic.iv_failure"; ref.buffer.markDirty();
            checks.rejected(job, job.error);
            ParallelEvents.waiting(machine, job, job.error, null, ref.buffer);
            rejectionDetails.put(job.id, nativeDetail("fault", failure.getClass().getSimpleName()));
            IvTaskLog.error(ref.buffer, job, "NATIVE_PREPARE", failure);
        }
    }
    private static GTRecipe repeatStellarRecipe(GTRecipe recipe, long repeats) {
        GTRecipe copy = recipe.copy(); copy.data = recipe.data.copy();
        RecipeExtensionCopier.copy(recipe, copy);
        copy.tickInputs.remove(EURecipeCapability.CAP);
        GTRecipe repeated = RecipeCalculationHelper.INSTANCE.multipleRecipe(copy, repeats);
        IGTRecipe.of(repeated).setRealParallels(Math.multiplyExact(
                Math.max(1, IGTRecipe.of(recipe).getRealParallels()), repeats));
        return repeated;
    }
    private void advance(List<Ref> all) {
        long parallelBudget = parallelBudget();
        long powerBudget = inputPower();
        long installedPower = powerBudget;
        var running = new ArrayList<>(runningSelector.select(all.stream().filter(ref -> ref.job.active() && !ref.job.halted).toList(),
                IvMachineScope.activeThreads(machine), ref -> ref.job.id));
        if (!running.isEmpty()) Collections.rotate(running, Math.floorMod(powerRotation++, running.size()));
        boolean callbacks = false;
        for (var ref : running) {
            var job = ref.job;
            if (job.nativeCapacity > parallelBudget) { waiting(ref, "gtl_enhancedcore.diagnostic.iv_parallel"); continue; }
            parallelBudget -= job.nativeCapacity;
            if (!allowed(ref)) continue;
            if (job.nativeRecipe == null) throw new IllegalStateException("Missing native batch tick snapshot");
            GTRecipe tick = IvNativeRecipeContext.tickRecipe(job.nativeRecipe);
            var conditions = job.nativeRecipe.checkConditions(logic);
            if (!conditions.isSuccess()) {
                waiting(ref, "gtl_enhancedcore.diagnostic.conditions", resultDetail(conditions, "gtl_enhancedcore.diagnostic.conditions"));
                continue;
            }
            // Earlier DT-3 wireless batches retained a positive-EU native snapshot but a zero ledger.
            // Keep committed materials/progress; bill only future working ticks, never past progress.
            if (logic instanceof Dt3Logic && job.nativeWireless && job.nativeWirelessEUt.signum() == 0
                    && job.energyLeft.signum() == 0 && job.energyTotal.signum() == 0) {
                long cost = RecipeHelper.getInputEUt(job.nativeRecipe);
                if (cost > 0) {
                    job.nativeWirelessEUt = BigInteger.valueOf(cost);
                    job.energyTotal = job.energyLeft = job.nativeWirelessEUt.multiply(BigInteger.valueOf(job.duration - job.elapsed));
                    ref.buffer.markDirty();
                }
            }
            BigInteger payment = (job.nativeWireless ? job.nativeWirelessEUt : BigInteger.valueOf(job.eut)).min(job.energyLeft);
            var wireless = wireless();
            if (job.nativeWireless) {
                if (wireless == null) {
                    checks.special(job, "offline");
                    waiting(ref, "gtl_enhancedcore.diagnostic.power", nativeDetail("wireless_offline"));
                    continue;
                }
            }
            boolean research = job.nativeRecipe.data.getBoolean("duration_is_total_cwu");
            IvNativeRecoveryState.PaidTick nextTick;
            // Keep all CWU receipts open until the order's EU payment has also succeeded.
            try (var callback = access.iv$recipeContext(job.nativeRecipe, job.recipe, job.elapsed, job.duration);
                 var context = IvComputationContext.begin(job, logic, tick);
                 var scope = ComputationRecipes.begin(machine, tick)) {
                var tickMatch = tick.matchTickRecipe(recipeMachine);
                if (!tickMatch.isSuccess()) {
                    waiting(ref, "gtl_enhancedcore.diagnostic.conditions", resultDetail(tickMatch, "gtl_enhancedcore.diagnostic.conditions"));
                    continue;
                }
                if (!job.nativeWireless) checks.sharedPower(job, installedPower, null);
                if (!powerReady(ref, payment, job.nativeWireless ? wireless : null, powerBudget)) continue;
                if (!callbacks) {
                    if (!access.iv$onWorking() || !logic.isWorkingEnabled()) {
                        for (var waiting : running)
                            waiting(waiting, "gtl_enhancedcore.diagnostic.conditions", nativeDetail("working", waiting.job.recipe.id.toString()));
                        return;
                    }
                    callbacks = true;
                }
                nextTick = research ? null : IvNativeRecoveryState.paid(job.energyLeft, payment, job.elapsed, job.duration);
                var tickResult = logic.handleTickRecipe(tick);
                if (!tickResult.isSuccess() || scope.failed()) {
                    if (research && tickResult.isSuccess()) checks.special(job, "compute");
                    waiting(ref, "gtl_enhancedcore.diagnostic.conditions", resultDetail(tickResult, "gtl_enhancedcore.diagnostic.conditions"));
                    continue;
                }
                if (job.nativeWireless) {
                    if (payment.signum() > 0 && !wireless.consumeEnergy(payment.negate())) {
                        waiting(ref, "gtl_enhancedcore.diagnostic.power", nativeDetail("wireless_energy", payment.toString(), wireless.getMaxAvailableEnergy().toString()));
                        continue;
                    }
                } else if (logic instanceof Dt3Logic dt3) {
                    if (!dt3.payIv(payment.longValueExact())) {
                        waiting(ref, "gtl_enhancedcore.diagnostic.power");
                        continue;
                    }
                } else if (payment.signum() > 0) {
                    long paid = payment.longValueExact();
                    var energy = ((WorkableElectricMultiblockMachine) machine).getEnergyContainer();
                    var grid = GridEnergyInputs.find((WorkableElectricMultiblockMachine) machine);
                    var receipt = new GridFlow.Receipt();
                    long removed = grid == null ? GridEnergyInputs.remove(energy, null, paid)
                            : receipt.pay(() -> grid.gridEnergyPay(paid)) ? paid : 0;
                    if (removed != paid) {
                        if (removed < 0 || removed > paid || removed > 0 && GridEnergyInputs.refund(energy, grid, removed) != removed)
                            throw new IllegalStateException("Invalid native energy refund");
                        waiting(ref, "gtl_enhancedcore.diagnostic.power", grid == null
                                ? nativeDetail("power", paid, powerBudget, GridEnergyInputs.stored((WorkableElectricMultiblockMachine) machine))
                                : MachineDiagnostics.power((WorkableElectricMultiblockMachine) machine, paid));
                        continue;
                    }
                    if (paid > 0) ComputationRecipes.undoOnFailure(() -> {
                        if (grid == null ? GridEnergyInputs.refund(energy, null, paid) != paid
                                : !receipt.refund(() -> grid.gridEnergyTransfer(BigInteger.valueOf(paid))))
                            throw new IllegalStateException("Native energy refund was incomplete");
                    });
                }
                scope.commit(true);
                if (research) {
                    long total = ComputationAmounts.total(job.nativeRecipe);
                    checks.research(job, total);
                    boolean complete = job.nativeComputation.completed(total) == total;
                    // Research pays per actual working tick; retain just the next tick's payment.
                    BigInteger nextPayment = complete ? BigInteger.ZERO
                            : job.nativeWireless ? job.nativeWirelessEUt : BigInteger.valueOf(job.eut);
                    nextTick = new IvNativeRecoveryState.PaidTick(nextPayment,
                            job.nativeComputation.projected(total, job.duration), complete);
                    if (!complete) job.energyTotal = job.energyTotal.add(nextPayment);
                }
                if (!job.nativeWireless && payment.signum() > 0) {
                    long paid = payment.longValueExact();
                    var grid = GridEnergyInputs.find((WorkableElectricMultiblockMachine) machine);
                    if (grid == null || !grid.gridEnergyUnboundedPower()) powerBudget -= paid;
                    currentGridEUt = currentGridEUt.add(payment);
                    currentEUt = com.gtl.enhancedcore.common.recipe.GridRecipePayment.availableAsLong(currentGridEUt);
                }
            }
            ProductionMeter.advanced(machine, job.id, job.parallel, 1, payment);
            if (job.trace != null) job.trace.advanced();
            job.waitingDetail = null;
            job.energyLeft = nextTick.energyLeft(); job.elapsed = nextTick.elapsed(); job.error = "";
            checks.advanced(job, payment);
            ParallelEvents.advanced(machine, job);
            if (logic instanceof Dt3Logic dt3) dt3.advancedIv(job, nextTick.complete(), payment.longValueExact());
            rejectionDetails.remove(job.id); advanced = true;
            if (IvTaskLog.TRACE_TICKS) IvTaskLog.event(ref.buffer, job, "NATIVE_ADVANCE", "PAID",
                    "paidEU", payment.toString(), "energyLeft", job.energyLeft.toString(), "elapsed", job.elapsed, "duration", job.duration);
            if (nextTick.complete()) {
                GTRecipe completedRecipe = job.nativeRecipe;
                ProductionMeter.completed(machine, job.id, job.completion);
                job.completeBatch();
                checks.complete(job);
                job.nativeRecipe = null; job.nativeWireless = false; job.nativeWirelessEUt = BigInteger.ZERO;
                job.nativeCapacity = 0;
                job.validateAccounting();
                ref.buffer.markDirty();
                if (all.stream().noneMatch(other -> other.job.active() && other.job.cycle.equals(job.cycle))) {
                    try (var callback = access.iv$recipeContext(completedRecipe, job.recipe, job.elapsed, job.duration)) {
                        recipeMachine.afterWorking();
                    }
                }
                IvTaskLog.event(ref.buffer, job, "BATCH_COMPLETE", "OK",
                        "remaining", job.remaining, "completedOperations", job.completedOperations, "pending", IvTaskLog.stockField(job.pending));
            }
            ref.buffer.markDirty();
        }
    }
    private void flush(Ref ref) {
        var job = ref.job;
        boolean hadPending = !job.pending.isEmpty();
        if (!StockControl.sameNetwork(ref.buffer, job)) {
            waiting(ref, "gtl_enhancedcore.diagnostic.iv_ae"); return;
        }
        var grid = hadPending ? ref.buffer.getGrid() : null;
        if (hadPending && (grid == null || !ref.buffer.getMainNode().isActive())) {
            job.clearOutputRetry(); waiting(ref, "gtl_enhancedcore.diagnostic.iv_ae"); return;
        }
        long gameTick = ref.buffer.getLevel().getGameTime();
        if (hadPending && !job.canRetryOutput(gameTick, grid)) return;
        Component outputDetail = null;
        boolean madeProgress = false;
        if (!job.pending.isEmpty()) {
            int budget = IvWorkBudget.TRANSFERS_PER_JOB;
            int initialSize = job.pending.size();
            var iterator = job.pending.entrySet().iterator();
            while (iterator.hasNext() && budget-- > 0) {
                var entry = iterator.next(); long offered = entry.getValue();
                var transfer = IvOutputTransfer.transfer(grid.getEnergyService(), grid.getStorageService().getInventory(),
                        entry.getKey(), offered, IActionSource.ofMachine(ref.buffer));
                ParallelEvents.transfer(machine, job, entry.getKey(), transfer, ref.buffer);
                long inserted = transfer.inserted();
                if (inserted > 0) ProductionMeter.delivered(machine, job.id, entry.getKey(), job.deliveredProduct(entry.getKey(), inserted));
                if (inserted > 0) madeProgress = true;
                if (transfer.remaining() > 0 && outputDetail == null) {
                    outputDetail = transfer.detail(entry.getKey());
                    if (inserted == 0 && (!job.error.equals("gtl_enhancedcore.diagnostic.output")
                            || Math.floorMod(machine.getOffsetTimer(), 200) == 0 || IvTaskLog.TRACE_TICKS))
                        IvTaskLog.event(ref.buffer, job, "OUTPUT", transfer.state().name(),
                                "key", entry.getKey().toTagGeneric().toString(), "offered", offered,
                                "storable", transfer.storable(), "availableAE", Double.toString(transfer.availableAE()));
                }
                if (inserted == 0) continue;
                IvTaskLog.event(ref.buffer, job, "OUTPUT", "OK", "key", entry.getKey().toTagGeneric().toString(),
                        "offered", offered, "inserted", inserted, "left", offered - inserted);
                if (inserted == offered) iterator.remove(); else entry.setValue(offered - inserted);
                ref.buffer.markDirty();
            }
            IvWorkBudget.rotateOutputs(job.pending, initialSize);
        }
        acknowledgeDelivery(ref);
        if (!job.pending.isEmpty()) {
            if (!madeProgress) job.deferOutputRetry(gameTick, grid); else job.clearOutputRetry();
            waiting(ref, "gtl_enhancedcore.diagnostic.output", outputDetail != null ? outputDetail : nativeDetail("output", job.pending.size()));
        } else if (hadPending) {
            job.clearOutputRetry();
            job.error = ""; rejectionDetails.remove(job.id);
        }
    }
    private void acknowledgeDelivery(Ref ref) {
        var job = ref.job;
        if (job.pending.isEmpty() && job.pendingOperations > 0) {
            job.deliveredOperations = Math.addExact(job.deliveredOperations, job.pendingOperations); job.pendingOperations = 0;
            job.validateAccounting(); ref.buffer.markDirty();
            checks.delivered(job);
            IvTaskLog.event(ref.buffer, job, "BATCH_DELIVERED", "OK", "deliveredOperations", job.deliveredOperations);
        }
    }
    private void waiting(Ref ref, String reason) {
        waiting(ref, reason, Component.translatable(reason));
    }
    private void waiting(Ref ref, String reason, Component detail) {
        if (!reason.equals(ref.job.error)) IvTaskLog.event(ref.buffer, ref.job, "WAIT", "PAUSED",
                "reason", reason, "remaining", ref.job.remaining, "inventory", IvTaskLog.stockField(ref.job.inventory));
        ref.job.error = reason;
        ref.job.waitingDetail = detail;
        checks.rejected(ref.job, reason);
        ParallelEvents.waiting(machine, ref.job, reason, detail, ref.buffer);
        rejectionDetails.put(ref.job.id, detail);
    }
    /** UI totals may exceed long; even halted records with invalid signed values retain their exact sum. */
    private static final class OrderTotal {
        private long value;
        private BigInteger wide;

        void add(long increment) {
            if (increment == 0) return;
            if (wide == null && increment > 0 && value <= Long.MAX_VALUE - increment) {
                value += increment;
            } else {
                if (wide == null) wide = BigInteger.valueOf(value);
                wide = wide.add(BigInteger.valueOf(increment));
            }
        }

        String decimal() { return wide == null ? Long.toString(value) : wide.toString(); }
    }

    private void publish(List<Ref> all) {
        CompoundTag summary = new CompoundTag(); ListTag rows = new ListTag();
        var reasons = new ArrayList<Component>();
        for (var reason : machineDetails) if (reasons.size() < 8 && !reasons.contains(reason)) reasons.add(reason);
        var remaining = new OrderTotal();
        var running = new OrderTotal();
        String defaultKey = null;
        Component defaultReason = null;
        int active = 0, outputWaiting = 0;
        Ref shown = null;
        Map<AEKey, Long> products = new LinkedHashMap<>();
        for (var ref : all) {
            var job = ref.job;
            checks.publish(job, job.halted && !(logic instanceof Dt3Logic) ? 0 : job.nativeCapacity);
            if (logic instanceof Dt3Logic dt3) dt3.observeIv(job);
            remaining.add(job.remaining);
            running.add(job.parallel);
            if (job.active()) {
                active++; if (shown == null) shown = ref;
                job.completion.forEach((key, count) -> products.merge(key, count, (a,b) -> a > Long.MAX_VALUE-b ? Long.MAX_VALUE : a+b));
            }
            if (!job.pending.isEmpty()) outputWaiting++;
            if (!job.pending.isEmpty() && !job.halted && job.error.isEmpty())
                waiting(ref, "gtl_enhancedcore.diagnostic.output", nativeDetail("output", job.pending.size()));
            Component reason = null;
            if (!job.error.isEmpty()) {
                if (message.isEmpty()) message = job.error;
                if (rows.size() < 6 || reasons.size() < 8) {
                    reason = rejectionDetails.get(job.id);
                    if (reason == null) {
                        // Only a local, argument-free display fallback. Custom details still win per UUID.
                        if (!job.error.equals(defaultKey)) {
                            defaultKey = job.error;
                            defaultReason = Component.translatable(defaultKey);
                        }
                        reason = defaultReason;
                    }
                }
                if (reasons.size() < 8 && !reasons.contains(reason)) reasons.add(reason);
            }
            if (rows.size() >= 6) continue;
            CompoundTag row = new CompoundTag(); row.putInt("slot", job.slot+1);
            row.putString("id", job.id.toString()); row.putLong("buffer", ref.buffer.getPos().asLong());
            row.putString("type", job.recipe.recipeType.registryName.toString()); row.putString("recipe", job.recipe.id.toString());
            row.putLong("total", job.totalOperations); row.putLong("remaining", job.remaining); row.putLong("running", job.parallel);
            row.putLong("completed", job.completedOperations); row.putLong("delivered", job.deliveredOperations);
            row.putLong("cancelled", job.cancelledOperations); row.putBoolean("waitingOutput", !job.pending.isEmpty());
            row.putBoolean("halted", job.halted); row.putString("reasonKey", job.error);
            if (reason != null) row.putString("reasonJson", Component.Serializer.toJson(reason));
            row.putInt("batchPercent", job.active() ? (int)Math.min(100, 100L*job.elapsed/Math.max(1, job.duration)) : 0);
            rows.add(row);
        }
        summary.put("orders", rows); summary.putInt("count", all.size()); summary.putInt("active", active);
        summary.putInt("outputWaiting", outputWaiting); summary.putString("remaining", remaining.decimal()); summary.putString("running", running.decimal());
        summary.putLong("parallelHatch", IvMachineScope.parallel(machine, null)); summary.putInt("threads", IvMachineScope.threads(machine));
        checks.published(summary.getLong("parallelHatch"), summary.getInt("threads"));
        summary.putBoolean("unlimited", IvMachineScope.unlimitedParallel(machine));
        summary.putBoolean("unlimitedThreads", IvMachineScope.unlimitedThreads(machine));
        // 显示容量 = 并行 × 线程（与上方 threads 同行同源），避免未装总成时出现「线程 N 但总容量 1」。
        summary.putLong("budget", IvMachineScope.displayCapacity(machine)); summary.putLong("eut", currentEUt);
        if (currentGridEUt.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0)
            summary.putString("wideEut", currentGridEUt.toString());
        summary.putLong("inputPower", inputPower()); summary.putBoolean("available", true);
        summary.putBoolean("enabled", logic.isWorkingEnabled()); storeReasons(summary, reasons);
        summary.putBoolean("nativeSharedBudget", !IvMachineScope.batching(machine));
        GTRecipe display = null; int elapsed = 0, ticks = 0;
        if (shown != null) {
            display = shown.job.recipe.copy(); display.outputs.clear(); display.tickInputs.clear();
            var items = new ArrayList<Content>(); var fluids = new ArrayList<Content>();
            products.forEach((key,count) -> {
                if (key instanceof AEItemKey item) {
                    var ingredient = LongIngredient.create(item.toStack(1)); ingredient.setActualAmount(count);
                    items.add(new Content(ingredient, 10000, 10000, 0, null, null));
                } else if (key instanceof AEFluidKey fluid) {
                    fluids.add(new Content(FluidIngredient.of(FluidStack.create(fluid.getFluid(), count, fluid.getTag())), 10000, 10000, 0, null, null));
                }
            });
            if (!items.isEmpty()) display.outputs.put(ItemRecipeCapability.CAP, items);
            if (!fluids.isEmpty()) display.outputs.put(FluidRecipeCapability.CAP, fluids);
            display.tickInputs.put(EURecipeCapability.CAP, List.of(new Content(currentEUt, 10000, 10000, 0, null, null)));
            IGTRecipe.of(display).setHasTick(true); elapsed = shown.job.elapsed; ticks = shown.job.duration;
        }
        access.iv$publish(summary, message, display, elapsed, ticks, !logic.isWorkingEnabled() ? RecipeLogic.Status.SUSPEND
                : advanced ? RecipeLogic.Status.WORKING : shown != null || !message.isEmpty()
                        ? RecipeLogic.Status.WAITING : RecipeLogic.Status.IDLE);
    }
}
