package com.gtl.enhancedcore.common.recipe.iv;

import com.gtl.enhancedcore.common.parallelcheck.ParallelSignals;
import com.gtl.enhancedcore.common.parallelcheck.ParallelEvents;

import com.gtl.enhancedcore.common.production.ProductionMeter;
import com.gtl.enhancedcore.common.production.StockControl;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.recipe.*;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gtl.enhancedcore.common.machine.TieredParallelMachine;
import com.gtl.enhancedcore.common.recipe.MachineDiagnostics;
import com.gtl.enhancedcore.common.recipe.RecipePowerBudget;
import com.gtl.enhancedcore.common.recipe.GridEnergyInputs;
import com.gtl.enhancedcore.common.machine.galaxy.GalaxyLinks;
import com.gtl.enhancedcore.common.machine.galaxy.GalaxyPower;
import com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import com.gtladd.gtladditions.utils.recipe.RecipeCalculationHelper;
import java.math.BigInteger;
import com.gtl.enhancedcore.common.grid.GridFlow;
import com.gtl.enhancedcore.common.grid.GridGuard;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import org.gtlcore.gtlcore.api.recipe.ingredient.LongIngredient;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEFluidKey;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import org.gtlcore.gtlcore.api.recipe.IGTRecipe;
import org.gtlcore.gtlcore.api.recipe.IParallelLogic;
import org.gtlcore.gtlcore.api.recipe.RecipeExtensionCopier;

/** Compatible with the existing GTLAdd machine getter, but never enters its global input/merge path. */
public final class IvRecipeLogic extends GTLAddMultipleRecipesLogic {
    private static final ManagedFieldHolder IV_FIELDS = new ManagedFieldHolder(IvRecipeLogic.class, MANAGED_FIELD_HOLDER);
    private final IvOrderSelector<Ref> selector = new IvOrderSelector<>();
    private final IvOrderSelector<Ref> runningSelector = new IvOrderSelector<>();
    private final IvOrderSelector<Ref> deliverySelector = new IvOrderSelector<>();
    @DescSynced private String message = "";
    @Persisted @DescSynced private String fault = "";
    @Persisted @DescSynced private boolean ivWorkingEnabled = true;
    @DescSynced private int queuedTasks;
    @DescSynced private int runningTasks;
    @DescSynced private long currentEUt;
    private BigInteger currentGridEUt = BigInteger.ZERO;
    @DescSynced private long inputPower;
    @DescSynced private long inputAmperage;
    @DescSynced private CompoundTag orderSummary = new CompoundTag();
    @DescSynced private String diagnosticJson = "";
    private final Map<UUID, Component> waitingReasons = new HashMap<>();
    private int powerRotation;
    private boolean legacy;
    private boolean advancedThisTick;
    private boolean partsAvailable;
    private final IvIdleOrderPolling idlePolling = new IvIdleOrderPolling();
    private ParallelSignals checks = ParallelSignals.NONE;
    private record Ref(MEPatternBufferPartMachine buffer, IvJob job) {}

    public IvRecipeLogic(TieredParallelMachine machine) { super(machine); }
    @Override public int getMultipleThreads() {
        TieredParallelMachine machine = (TieredParallelMachine)getMachine();
        return IvMachineScope.unlimited(machine) ? Integer.MAX_VALUE
                : IvMachineScope.crossRecipeEnabled(machine) ? IvMachineScope.threads(machine) : GalaxyLinks.threads(machine, 1);
    }
    @Override protected double getEuMultiplier() {
        if (!((TieredParallelMachine)getMachine()).ivMaintenancePenalty()) return super.getEuMultiplier();
        var maintenance = ((org.gtlcore.gtlcore.api.machine.trait.IRecipeCapabilityMachine)getMachine()).getMaintenanceMachine();
        double multiplier = maintenance == null ? 1.0 : maintenance.getDurationMultiplier();
        return getReductionEUt() * getReductionDuration()
                * com.gtl.enhancedcore.common.recipe.IvMaintenancePolicy.durationMultiplier(multiplier);
    }
    public String getMessage() { return fault.isEmpty() ? message : fault; }
    public Component getDiagnosticReason() {
        if (!fault.isEmpty()) return Component.translatable(fault);
        Component detail = MachineDiagnostics.decode(diagnosticJson);
        return detail != null ? detail : message.isEmpty() ? null : Component.translatable(message);
    }
    public int getQueuedTasks() { return queuedTasks; }
    public int getRunningTasks() { return runningTasks; }
    public long getCurrentEUt() { return currentEUt; }
    public long getInputPower() { return inputPower; }
    public long getInputAmperage() { return inputAmperage; }
    public void clearInputPower() { inputPower=0; inputAmperage=0; currentEUt=0; currentGridEUt=BigInteger.ZERO; partsAvailable=false; idlePolling.reset(); }
    public void refreshInputPower() {
        var machine=(TieredParallelMachine)getMachine();
        long power=0,amps=0;
        for(var energy : GridEnergyInputs.energyInputs(machine)) {
            long amperage=Math.max(0,energy.getInputAmperage());
            power=RecipePowerBudget.add(power, GridEnergyInputs.power(energy));
            amps=RecipePowerBudget.add(amps, amperage);
        }
        boolean changed = inputPower != power || inputAmperage != amps;
        inputPower=power;
        inputAmperage=amps;
        if (!changed) return;
        for(var buffer:IvBuffers.collect(machine))
            IvTaskLog.event(buffer,null,"REFORM_POWER","RECALCULATED","inputPower",inputPower,"inputAmperage",inputAmperage,"tier",machine.getTier());
    }
    public CompoundTag getOrderSummary() { return orderSummary.copy(); }
    @Override public ManagedFieldHolder getFieldHolder() { return IV_FIELDS; }
    @Override public boolean isWorkingEnabled() { return ivWorkingEnabled; }
    @Override public void setWorkingEnabled(boolean enabled) {
        idlePolling.reset();
        if (enabled) fault = "";
        ivWorkingEnabled = enabled;
        super.setWorkingEnabled(enabled);
        updateTickSubscription(); getMachine().markDirty();
        if (!getMachine().isRemote()) for (var buffer : IvBuffers.collect((TieredParallelMachine)getMachine()))
            IvTaskLog.event(buffer, null, "WORKING_ENABLED", enabled ? "RESUME" : "PAUSE");
    }
    @Override public void findAndHandleRecipe() {
        if (!IvMachineScope.crossRecipeEnabled((TieredParallelMachine)getMachine())) super.findAndHandleRecipe();
    }
    @Override public void onRecipeFinish() {
        if (!IvMachineScope.crossRecipeEnabled((TieredParallelMachine)getMachine())) super.onRecipeFinish();
    }
    @Override public void resetRecipeLogic() {
        idlePolling.reset();
        // All real tasks live in their buffers. A structural reset only clears the display.
        if (!IvMachineScope.crossRecipeEnabled((TieredParallelMachine)getMachine()) || !legacy) super.resetRecipeLogic();
    }
    @Override public void loadCustomPersistedData(CompoundTag tag) {
        idlePolling.reset();
        super.loadCustomPersistedData(tag); legacy = !tag.getBoolean("ivManagedLogic");
    }
    @Override public void saveCustomPersistedData(CompoundTag tag, boolean forDrop) {
        super.saveCustomPersistedData(tag, forDrop); tag.putBoolean("ivManagedLogic", !legacy);
    }
    @Override public void serverTick() {
        advancedThisTick = false;
        if (!IvMachineScope.crossRecipeEnabled((TieredParallelMachine)getMachine())) {
            idlePolling.reset();
            super.serverTick();
            return;
        }
        tickIsolatedOrders();
    }
    private void tickIsolatedOrders() {
        if (!fault.isEmpty()) return;
        try { tickTasks(); }
        catch (RuntimeException failure) {
            idlePolling.reset();
            fault = "gtl_enhancedcore.diagnostic.iv_failure";
            currentEUt = 0; currentGridEUt = BigInteger.ZERO;
            ivWorkingEnabled = false; setStatus(Status.SUSPEND); getMachine().markDirty();
            IvTaskLog.error(null, null, "MACHINE_TICK", failure);
        } finally { checks = ParallelSignals.NONE; }
    }
    /** One extra, fully settled work tick; never advance the display-only progress field. */
    public boolean accelerateTick() {
        advancedThisTick = false;
        serverTick();
        return advancedThisTick;
    }
    private void tickTasks() {
        TieredParallelMachine machine = (TieredParallelMachine)getMachine();
        if (machine.isRemote()) return;
        boolean enabled = isWorkingEnabled();
        advancedThisTick = false;
        currentEUt = 0; currentGridEUt = BigInteger.ZERO;
        if (!machine.isRecipeLogicAvailable()) {
            idlePolling.reset();
            partsAvailable = false;
            message = machine.isFormed() ? "gtl_enhancedcore.diagnostic.parts_unloaded" : "";
            diagnosticJson = "";
            return;
        }
        boolean legacyPaid = legacy && lastRecipe != null && duration > 0;
        boolean emptyOrders = !legacyPaid && machine.hasProxies() && allOrdersEmpty(machine);
        if (!idlePolling.shouldRun(machine.getOffsetTimer(), emptyOrders, enabled)) return;
        if (emptyOrders || !partsAvailable || Math.floorMod(machine.getOffsetTimer(), 20) == 0) refreshInputPower();
        partsAvailable = true;
        List<MEPatternBufferPartMachine> buffers = IvBuffers.collect(machine);
        List<Ref> all = new ArrayList<>();
        message = buffers.isEmpty() ? "gtl_enhancedcore.diagnostic.iv_native_buffer" : "";
        diagnosticJson = "";
        for (var buffer : buffers) {
            if (!IvBuffers.bind(buffer, machine)) { message = IvBuffers.state(buffer).message; continue; }
            for (IvJob job : IvBuffers.jobs(buffer)) all.add(new Ref(buffer, job));
        }
        if (!waitingReasons.isEmpty())
            waitingReasons.keySet().retainAll(all.stream().map(ref -> ref.job.id).collect(java.util.stream.Collectors.toSet()));
        checks = ParallelSignals.begin(machine, false, false, false, all.isEmpty());
        for (Ref ref : all) {
            ref.job.validateAccounting();
            checks.track(ref.buffer, ref.job);
        }
        BigInteger stellarPower = GalaxyPower.availablePower(machine);
        if (stellarPower.signum() > 0) for (Ref ref : all) if (ref.job.active()) {
            var job = ref.job;
            var timing = com.gtl.enhancedcore.common.recipe.GalaxyBatchAccounting.plan(job.energyLeft,
                    Math.max(1, machine.getLimitedDuration() - job.elapsed), stellarPower);
            // A nearly depleted grid may imply more ticks than the persisted int counter holds.
            // Keep the existing debt/plan until funding recovers; advance still caps real payment.
            if (timing == null || timing.duration() > Integer.MAX_VALUE - job.elapsed) continue;
            job.ivGalaxy = true; job.ivGalaxyEUt = timing.eut();
            job.eut = timing.eut().min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact();
            job.duration = Math.addExact(job.elapsed, timing.duration()); ref.buffer.markDirty();
        }
        for (Ref ref : all) if(ref.job.active() && !ref.job.ivGalaxy && inputPower>0 && ref.job.supplyPower!=inputPower) retime(ref,machine);
        if (legacy && lastRecipe != null && duration > 0 && !isIdle()) {
            // Never guess which old buffer paid for an already-started pre-upgrade batch.
            message = "gtl_enhancedcore.diagnostic.iv_legacy";
            ivWorkingEnabled = false; setStatus(Status.SUSPEND); return;
        }
        legacy = false;
        var pendingDeliveries = new ArrayList<Ref>();
        for (Ref ref : all) {
            if (ref.job.pending.isEmpty()) flush(ref);
            else pendingDeliveries.add(ref);
        }
        for (Ref ref : IvWorkBudget.deliveries(pendingDeliveries, deliverySelector, ref -> ref.job.id)) flush(ref);
        for (var buffer : buffers) {
            IvBufferState state = IvBuffers.state(buffer);
            if (state != null && state.removeJobsIf(job -> {
                if (!job.done()) return false;
                ParallelEvents.retired(machine, job);
                checks.retired(job);
                waitingReasons.remove(job.id);
                IvTaskLog.event(buffer, job, "RETIRE", job.cancelled?"CANCELLED_AND_DRAINED":"FULLY_DELIVERED", "cancelledOperations",job.cancelledOperations,"completedOperations",job.completedOperations,
                        "deliveredOperations",job.deliveredOperations,"totalOperations",job.totalOperations); return true;
            })) {
                if (state.jobs.isEmpty()) state.message="";
                buffer.markDirty();
            }
        }
        all.removeIf(ref -> ref.job.done());
        if (inputPower <= 0 && !GalaxyLinks.active(machine)) for (Ref ref : all) {
            if (!ref.job.halted && ref.job.pending.isEmpty()) waiting(ref, "gtl_enhancedcore.diagnostic.power",
                    MachineDiagnostics.power(machine, ref.job.active() ? ref.job.eut : RecipeHelper.getInputEUt(ref.job.recipe)));
        }
        if (enabled && (inputPower > 0 || GalaxyLinks.active(machine)) && !buffers.isEmpty()) {
            start(all, machine);
            advance(all, machine);
        }
        Ref shown = all.stream().filter(ref -> ref.job.active()).findFirst().orElse(null);
        queuedTasks = all.size(); runningTasks = (int)all.stream().filter(ref -> ref.job.active()).count();
        ParallelEvents.cycle(machine, all.size(), enabled);
        checks.publishing(all.size(), enabled, null);
        updateOrderSummary(all, machine);
        if (shown == null) {
            lastRecipe = null; progress = 0; duration = 0; setStatus(enabled ? Status.IDLE : Status.SUSPEND);
        } else {
            lastRecipe = shown.job.recipe.copy();
            lastRecipe.outputs.clear();
            Map<AEKey, Long> batchOutputs = new LinkedHashMap<>();
            // Display totals must not pause valid, independently accounted tasks on overflow.
            for (Ref ref : all) if (ref.job.active()) ref.job.completion.forEach((key, amount) ->
                    batchOutputs.merge(key, amount, (left, right) -> left > Long.MAX_VALUE - right ? Long.MAX_VALUE : left + right));
            List<Content> items = new ArrayList<>(), fluids = new ArrayList<>();
            batchOutputs.forEach((key, count) -> {
                if (key instanceof AEItemKey item) {
                    var ingredient = LongIngredient.create(item.toStack(1)); ingredient.setActualAmount(count);
                    items.add(new Content(ingredient, 10000, 10000, 0, null, null));
                } else if (key instanceof AEFluidKey fluid) fluids.add(new Content(FluidIngredient.of(FluidStack.create(fluid.getFluid(), count, fluid.getTag())),10000,10000,0,null,null));
            });
            if (!items.isEmpty()) lastRecipe.outputs.put(ItemRecipeCapability.CAP, items);
            if (!fluids.isEmpty()) lastRecipe.outputs.put(FluidRecipeCapability.CAP, fluids);
            lastRecipe.tickInputs.put(EURecipeCapability.CAP, List.of(new Content(currentEUt, 10000, 10000, 0, null, null)));
            IGTRecipe.of(lastRecipe).setHasTick(true);
            duration = Math.max(1, shown.job.duration);
            progress = shown.job.elapsed;
            setStatus(!enabled ? Status.SUSPEND : advancedThisTick ? Status.WORKING : Status.WAITING);
        }
        if (message.isEmpty()) for (Ref ref : all) if (!ref.job.error.isEmpty()) {
            message = ref.job.error;
            diagnosticJson = Component.Serializer.toJson(waitingReasons.getOrDefault(ref.job.id, Component.translatable(message)));
            break;
        }
        if (message.isEmpty()) for (var buffer : buffers) if (!IvBuffers.state(buffer).message.isEmpty()) { message = IvBuffers.state(buffer).message; break; }
    }
    private boolean allOrdersEmpty(TieredParallelMachine machine) {
        var parts = machine.getParts();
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
    private void retime(Ref ref,TieredParallelMachine machine) {
        IvJob job=ref.job;
        try {
            var timing=IvRemainingTime.calculate(job.energyLeft,inputPower,job.elapsed,Math.max(1,machine.getLimitedDuration()));
            long oldEut=job.eut;int oldDuration=job.duration;
            job.eut=timing.eut();job.duration=timing.duration();job.supplyPower=inputPower;
            ref.buffer.markDirty();
            IvTaskLog.event(ref.buffer,job,"RETIME","UNPAID_ENERGY_PRESERVED","oldEut",oldEut,"eut",job.eut,"oldDuration",oldDuration,
                    "duration",job.duration,"elapsed",job.elapsed,"energyLeft",job.energyLeft.toString(),"energyTotal",job.energyTotal.toString(),"inputPower",inputPower);
        } catch(ArithmeticException failure) {
            job.error="gtl_enhancedcore.diagnostic.iv_retime";
            // Retry after another reformation; the tick payment cap still obeys the actual input power.
            job.supplyPower=inputPower;ref.buffer.markDirty();IvTaskLog.error(ref.buffer,job,"RETIME",failure);
        }
    }
    private boolean meetsRecipeConditions(Ref ref, TieredParallelMachine machine) {
        var recipe = ref.job.recipe;
        if (IGTRecipe.of(recipe).getEuTier() > machine.getTier()) {
            waiting(ref, "gtl_enhancedcore.diagnostic.voltage", MachineDiagnostics.voltage(machine, recipe));
            return false;
        }
        var condition = recipe.checkConditions(this);
        if (!condition.isSuccess()) {
            conditionFailure(ref, condition);
            return false;
        }
        return true;
    }
    private void start(List<Ref> all, TieredParallelMachine machine) {
        long budget = IvMachineScope.budget(machine);
        int slots = getMultipleThreads();
        int totalSlots = slots;
        long pool = budget, occupied = 0;
        for (Ref ref : all) if (ref.job.active()) {
            budget = Math.max(0, budget - ref.job.parallel); slots--;
            occupied = checks.occupied(occupied, ref.job.parallel);
        }
        checks.limits(pool, totalSlots, budget, slots, occupied);
        if (slots <= 0 || budget <= 0) {
            for (Ref ref : all) if (!ref.job.halted && !ref.job.active() && ref.job.pending.isEmpty() && ref.job.remaining > 0)
                waiting(ref, slots <= 0 ? "gtl_enhancedcore.diagnostic.iv_threads" : "gtl_enhancedcore.diagnostic.iv_parallel");
            return;
        }
        List<Ref> ready = new ArrayList<>();
        for (Ref ref : all) {
            IvJob job = ref.job;
            if (job.halted || job.active() || !job.pending.isEmpty() || job.remaining <= 0) continue;
            checks.candidate(job);
            if (isLock() && getLockRecipe() != null && (!getLockRecipe().id.equals(job.recipe.id)
                    || getLockRecipe().recipeType != job.recipe.recipeType)) { waiting(ref, "gtl_enhancedcore.diagnostic.iv_lock"); continue; }
            if (!meetsRecipeConditions(ref, machine)) continue;
            ready.add(ref);
        }
        // Background requests enter only after all runnable player orders have first choice.
        if (ready.stream().anyMatch(r -> r.job.producer == null)) ready.removeIf(r -> checks.filter(r.job, r.job.producer != null, true));
        ready.removeIf(r -> checks.filter(r.job, !StockControl.allowStart(r.buffer, r.job), false));
        if (ready.isEmpty()) return;
        List<Ref> chosen = new ArrayList<>(selector.select(ready, slots, ref -> ref.job.id));
        long[] wants = new long[chosen.size()];
        for (int i = 0; i < chosen.size(); i++) {
            IvJob job = chosen.get(i).job;
            long limit = Math.min(job.remaining, budget);
            wants[i] = IvRecipeInputs.maxParallel(job.recipe.inputs, job.inventory, availableVirtual(chosen.get(i)), limit,
                    checks.matching(job, limit, false));
            checks.matched(job, wants[i], false);
            if (wants[i] == 0) {
                Ref ref = chosen.get(i);
                String reason = "gtl_enhancedcore.diagnostic.iv_catalyst";
                if (!reason.equals(job.error)) IvTaskLog.event(ref.buffer, job, "CATALYST_CHECK", "INPUTS_MISSING",
                        "sharedCatalysts", IvTaskLog.stock(IvBuffers.sharedCatalysts(ref.buffer)),
                        "availableReadOnly", IvTaskLog.stock(availableVirtual(ref)));
                waiting(ref, reason);
            }
        }
        long[] allocation = FairBudget.divide(budget, wants, 0);
        String cycle = UUID.randomUUID().toString();
        for (int i = 0; i < chosen.size(); i++) {
            Ref ref = chosen.get(i);
            checks.allocation(ref.job, wants[i], allocation[i], 0);
            if (allocation[i] <= 0) continue;
            if (isLock() && getLockRecipe() != null && (!ref.job.recipe.id.equals(getLockRecipe().id)
                    || ref.job.recipe.recipeType != getLockRecipe().recipeType)) {
                waiting(ref, "gtl_enhancedcore.diagnostic.iv_lock");
                continue;
            }
            IvTaskLog.event(ref.buffer, ref.job, "ALLOCATE", "OK", "requested", wants[i], "granted", allocation[i], "sharedBudget", budget, "threadLimit", getMultipleThreads());
            prepare(ref, allocation[i], machine, cycle);
            if (isLock() && getLockRecipe() == null && ref.job.active() && !ref.job.halted) setLockRecipe(ref.job.recipe);
        }
    }
    private void prepare(Ref ref, long parallel, TieredParallelMachine machine, String cycle) {
        IvJob job = ref.job;
        try {
            checks.preparing(job);
            boolean stellar = GalaxyLinks.active(machine);
            GTRecipe scaleSource = job.recipe;
            if (stellar) {
                scaleSource = job.recipe.copy(); scaleSource.data = job.recipe.data.copy();
                scaleSource.tickInputs.remove(EURecipeCapability.CAP);
            }
            GTRecipe scaled = RecipeCalculationHelper.INSTANCE.multipleRecipe(scaleSource, parallel);
            if (IvRecipeInputs.plan(scaled, job.inventory, availableVirtual(ref), 1) == null) throw new IllegalStateException("整批原料预留未通过");
            BigInteger stellarTotal = stellar ? IvWideEnergy.total(Math.max(0, RecipeHelper.getInputEUt(job.recipe)),
                    job.recipe.duration, parallel, getEuMultiplier()) : BigInteger.ZERO;
            var stellarPower = stellar ? GalaxyPower.availablePower(machine) : BigInteger.ZERO;
            if (stellar && stellarTotal.signum() > 0 && stellarPower.signum() == 0) {
                waiting(ref, "gtl_enhancedcore.diagnostic.power"); return;
            }
            // A low positive balance can require more ticks than the job can store. Retry after recharge.
            var stellarTiming = stellar ? com.gtl.enhancedcore.common.recipe.GalaxyBatchAccounting.plan(
                    stellarTotal, Math.max(1, machine.getLimitedDuration()), stellarPower.max(BigInteger.ONE)) : null;
            if (stellar && stellarTiming == null) {
                waiting(ref, "gtl_enhancedcore.diagnostic.power"); return;
            }
            double totalEu = stellar ? 0 : getTotalEuOfRecipe(job.recipe) * parallel * getEuMultiplier();
            if (!stellar && (!Double.isFinite(totalEu) || totalEu < 0 || totalEu / inputPower > Integer.MAX_VALUE))
                throw new ArithmeticException("任务能量或计时超出有效范围");
            GTRecipe timing = stellar ? null : RecipeCalculationHelper.INSTANCE.buildNormalRecipe(List.of(), List.of(), totalEu,
                    inputPower, Math.max(1, machine.getLimitedDuration()));
            long eut = stellar ? stellarTiming.eut().min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact() : RecipeHelper.getInputEUt(timing);
            int ticks = stellar ? stellarTiming.duration() : timing.duration;
            checks.modified(job, parallel, parallel);
            var required = stellar ? stellarTiming.eut() : BigInteger.valueOf(eut);
            if (eut < 0 || ticks < 1) throw new IllegalStateException("任务计时无效");
            // Background starts cannot roll or commit against a partial first tick.
            long startupStored = job.producer != null && !stellar ? GridEnergyInputs.stored(machine) : -1;
            checks.supply(job, required, stellar ? stellarPower : null, stellar ? -1 : inputPower, startupStored, stellar ? "stellar" : "local");
            if (job.producer != null && !stellar && startupStored < eut) {
                waiting(ref, "gtl_enhancedcore.diagnostic.power", MachineDiagnostics.power(machine, eut));
                return;
            }
            checks.beforeGuard();
            boolean permitted = GridGuard.ready(machine, stellar ? com.gtl.enhancedcore.common.machine.galaxy.GalaxyWirelessEnergyHandler.forMachine(machine) : null, required);
            checks.guard(job);
            if (!permitted) {
                checks.special(job, "reserve");
                waiting(ref, "gtl_enhancedcore.diagnostic.power"); return;
            }
            if (!machine.beforeWorking(scaled)) { waiting(ref, "gtl_enhancedcore.diagnostic.start_rejected"); return; }
            // Roll once, only after all deterministic input checks. Keep the result with the active task.
            GTRecipe outputs = IParallelLogic.getRecipeOutputChance(machine, scaled);
            GTRecipe inputRoll = scaled.copy(); inputRoll.outputs.clear();
            RecipeExtensionCopier.copy(scaled, inputRoll);
            for (var entry : scaled.inputs.entrySet()) {
                List<Content> consumed = entry.getValue().stream().filter(content -> content.chance > 0).toList();
                if (!consumed.isEmpty()) inputRoll.outputs.put(entry.getKey(), consumed);
            }
            var rolledInputs = IParallelLogic.getRecipeOutputChance(machine, inputRoll).outputs;
            Map<AEKey, Long> consume = IvRecipeInputs.plan(rolledInputs, job.inventory, Map.of(), 1);
            if (consume == null) throw new IllegalStateException("任务原料在提交前发生变化");
            Map<AEKey, Long> produced = IvRecipeInputs.outputs(outputs.outputs);
            IvRecipeInputs.subtract(job.inventory, consume);
            checks.paidInputs(job);
            ProductionMeter.consumed(machine, job, consume);
            job.completion.clear(); job.completion.putAll(produced);
            job.remaining -= parallel; job.parallel = parallel;
            if (job.trace != null) job.trace.started();
            job.waitingDetail = null;
            job.cycle = cycle;
            job.eut = eut; job.duration = ticks; job.elapsed = 0;
            job.ivGalaxy = stellar; job.ivGalaxyEUt = stellar ? stellarTiming.eut() : BigInteger.ZERO;
            job.energyLeft = stellar ? stellarTotal : BigInteger.valueOf(eut).multiply(BigInteger.valueOf(ticks));
            job.energyTotal=job.energyLeft;job.supplyPower=inputPower;
            job.error = ""; waitingReasons.remove(job.id); ref.buffer.markDirty();
            job.validateAccounting();
            checks.started(job);
            ParallelEvents.started(machine, job);
            IvTaskLog.event(ref.buffer, job, "COMMIT_INPUT", "OK", "consumed", IvTaskLog.stock(consume), "left", IvTaskLog.stock(job.inventory));
            IvTaskLog.event(ref.buffer, job, "START", "OK", "parallel", parallel, "remaining", job.remaining,
                    "eut", eut, "duration", job.duration, "energy", job.energyLeft.toString(), "cycle", job.cycle, "completion", IvTaskLog.stock(job.completion),
                    "sharedCatalysts", IvTaskLog.stock(IvBuffers.sharedCatalysts(ref.buffer)));
        } catch (RuntimeException failure) {
            job.halted = true; job.error = "gtl_enhancedcore.diagnostic.iv_failure"; ref.buffer.markDirty();
            checks.rejected(job, job.error);
            ParallelEvents.waiting(machine, job, job.error, null, ref.buffer);
            IvTaskLog.error(ref.buffer, job, "PREPARE", failure);
        }
    }
    private void advance(List<Ref> all, TieredParallelMachine machine) {
        long reservationBudget = IvMachineScope.budget(machine);
        List<Ref> running = new ArrayList<>();
        for (Ref ref : runningSelector.select(all.stream().filter(ref -> ref.job.active() && !ref.job.halted).toList(), getMultipleThreads(), ref -> ref.job.id)) {
            if (ref.job.parallel > reservationBudget) { waiting(ref, "gtl_enhancedcore.diagnostic.iv_parallel"); continue; }
            running.add(ref); reservationBudget -= ref.job.parallel;
            checks.eligible(ref.job);
        }
        if (running.isEmpty()) return;
        if (!machine.onWorking()) {
            checks.workingDenied();
            message = "gtl_enhancedcore.diagnostic.conditions";
            return;
        }
        long[] wants = new long[running.size()];
        boolean[] eligible = new boolean[running.size()];
        for (int i = 0; i < wants.length; i++) {
            IvJob job = running.get(i).job;
            // Stellar orders validate once at their own payment point below.
            if (job.ivGalaxy || !meetsRecipeConditions(running.get(i), machine)) continue;
            eligible[i] = true;
            wants[i] = job.energyLeft.min(BigInteger.valueOf(job.eut)).longValueExact();
        }
        long[] grants = new long[running.size()];
        boolean physicalDemand = false;
        for (long want : wants) physicalDemand |= want > 0;
        BigInteger availableGrid = null, availableStellar = null;
        long localStock = -1, localRate = -1;
        if (physicalDemand) {
            var energy = machine.getEnergyContainer();
            var grid = GridEnergyInputs.find(machine);
            if (grid != null && grid.gridEnergyUnboundedPower()) {
                currentGridEUt = BigInteger.ZERO;
                availableGrid = grid.gridEnergyAvailable();
                grants = FairBudget.divide(availableGrid, wants, powerRotation++);
                BigInteger requested = BigInteger.ZERO;
                for (long grant : grants) requested = requested.add(BigInteger.valueOf(grant));
                if (com.gtl.enhancedcore.common.recipe.GridRecipePayment.pay(requested, false,
                        grid::gridEnergyAvailable, grid::gridEnergyTransfer)) currentGridEUt = requested;
                else java.util.Arrays.fill(grants, 0);
                currentEUt = com.gtl.enhancedcore.common.recipe.GridRecipePayment.availableAsLong(currentGridEUt);
            } else {
                localStock = GridEnergyInputs.stored(machine);
                long available = localRate = Math.min(inputPower, localStock);
                grants = FairBudget.divide(Math.max(0, available), wants, powerRotation++);
                long requested = 0; for (long grant : grants) requested = Math.addExact(requested, grant);
                long removed = GridEnergyInputs.remove(energy, grid, requested);
                if (removed < 0 || removed > requested) throw new IllegalStateException("能源容器返回了无效扣款量");
                currentEUt = removed; currentGridEUt = BigInteger.valueOf(removed);
                grants = FairBudget.divide(removed, grants, powerRotation);
            }
        }
        BigInteger[] payments = new BigInteger[running.size()];
        for (int i = 0; i < payments.length; i++) payments[i] = BigInteger.valueOf(grants[i]);
        var stellarWants = new BigInteger[running.size()];
        for (int i = 0; i < stellarWants.length; i++) {
            var job = running.get(i).job;
            stellarWants[i] = BigInteger.ZERO;
            if (!job.ivGalaxy) continue;
            if (!GalaxyLinks.active(machine)) {
                checks.special(job, "offline");
                waiting(running.get(i), "gtl_enhancedcore.diagnostic.power");
                continue;
            }
            if (!meetsRecipeConditions(running.get(i), machine)) continue;
            eligible[i] = true;
            stellarWants[i] = job.energyLeft.min(job.ivGalaxyEUt);
        }
        boolean stellarDemand = false;
        for (var want : stellarWants) stellarDemand |= want.signum() > 0;
        if (stellarDemand) {
            availableStellar = GalaxyPower.availablePower(machine);
            BigInteger[] stellarGrants = IvWideEnergy.divide(availableStellar, stellarWants, powerRotation++);
            BigInteger stellarPayment = BigInteger.ZERO; for (var grant : stellarGrants) stellarPayment = stellarPayment.add(grant);
            if (stellarPayment.signum() > 0 && GalaxyPower.pay(machine, stellarPayment)) {
                for (int i = 0; i < payments.length; i++) payments[i] = payments[i].add(stellarGrants[i]);
                currentGridEUt = currentGridEUt.add(stellarPayment);
                currentEUt = currentGridEUt.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact();
            }
        }
        for (int i = 0; i < running.size(); i++) {
            Ref ref = running.get(i); IvJob job = ref.job;
            if (!eligible[i]) continue;
            checks.sharedPower(job, job.ivGalaxy || availableGrid != null ? -1 : inputPower, currentGridEUt);
            checks.supply(job, job.ivGalaxy ? stellarWants[i] : wants[i] == grants[i] ? payments[i] : BigInteger.valueOf(wants[i]),
                    job.ivGalaxy ? availableStellar : availableGrid, job.ivGalaxy ? -1 : localRate,
                    job.ivGalaxy ? -1 : localStock, job.ivGalaxy ? "stellar" : availableGrid != null ? "grid" : "local");
            if (payments[i].signum() == 0 && job.energyLeft.signum() > 0) {
                waiting(ref, "gtl_enhancedcore.diagnostic.power", MachineDiagnostics.power(machine, job.eut));
                continue;
            }
            advancedThisTick = true; job.error = ""; waitingReasons.remove(job.id);
            // The machine's input power is shared. Estimate with this order's actual allocation,
            // without turning paid-energy percentage into fictitious elapsed seconds.
            if (!job.ivGalaxy && grants[i] > 0) job.duration = IvRemainingTime.estimatedDuration(job.energyLeft, grants[i],
                    job.elapsed, Math.max(1, machine.getLimitedDuration()));
            ProductionMeter.advanced(machine, job.id, job.parallel, 1, payments[i]);
            if (job.trace != null) job.trace.advanced();
            job.waitingDetail = null;
            job.energyLeft = job.energyLeft.subtract(payments[i]);
            if (job.elapsed < job.duration) job.elapsed++;
            checks.advanced(job, payments[i]);
            ParallelEvents.advanced(machine, job);
            if (IvTaskLog.TRACE_TICKS) IvTaskLog.event(ref.buffer, job, "ADVANCE", "OK", "requestedEU", job.ivGalaxy ? stellarWants[i].toString() : wants[i], "paidEU", payments[i].toString(),
                    "energyLeft", job.energyLeft.toString(), "elapsed", job.elapsed, "minimumTicks", job.duration);
            if (job.energyLeft.signum() == 0 && job.elapsed >= job.duration) {
                ProductionMeter.completed(machine, job.id, job.completion);
                job.completeBatch();
                checks.complete(job);
                // Maintenance is charged once for the admitted group, not once per parallel task.
                if (all.stream().noneMatch(other -> other.job.active() && other.job.cycle.equals(job.cycle))) {
                    try { machine.afterWorking(); }
                    catch (RuntimeException failure) { IvTaskLog.error(ref.buffer, job, "FINISH_CALLBACK", failure); }
                }
                IvTaskLog.event(ref.buffer, job, "BATCH_COMPLETE", "OK", "remaining", job.remaining, "completedOperations", job.completedOperations, "totalOperations", job.totalOperations, "pending", IvTaskLog.stock(job.pending));
            }
            ref.buffer.markDirty();
        }
    }
    private void flush(Ref ref) {
        IvJob job = ref.job;
        if (job.pending.isEmpty()) {
            acknowledgeDelivery(ref); return;
        }
        if (!StockControl.sameNetwork(ref.buffer, job)) {
            waiting(ref, "gtl_enhancedcore.diagnostic.iv_ae"); return;
        }
        var grid = ref.buffer.getGrid();
        if (grid == null || !ref.buffer.getMainNode().isActive()) {
            job.clearOutputRetry();
            waiting(ref, "gtl_enhancedcore.diagnostic.iv_ae");
            return;
        }
        long gameTick = ref.buffer.getLevel().getGameTime();
        if (!job.canRetryOutput(gameTick, grid)) return;
        Component outputDetail = null;
        boolean madeProgress = false;
        int transfers = 0;
        int initialSize = job.pending.size();
        var iterator = job.pending.entrySet().iterator();
        while (iterator.hasNext() && transfers++ < IvWorkBudget.TRANSFERS_PER_JOB) {
            var entry = iterator.next();
            var transfer = IvOutputTransfer.transfer(grid.getEnergyService(), grid.getStorageService().getInventory(),
                    entry.getKey(), entry.getValue(), IActionSource.ofMachine(ref.buffer));
            ParallelEvents.transfer((TieredParallelMachine) getMachine(), job, entry.getKey(), transfer, ref.buffer);
            long inserted = transfer.inserted();
            if (inserted > 0) ProductionMeter.delivered(getMachine(), job.id, entry.getKey(), job.deliveredProduct(entry.getKey(), inserted));
            if (inserted > 0) madeProgress = true;
            if (transfer.remaining() > 0 && outputDetail == null) {
                outputDetail = transfer.detail(entry.getKey());
                if (inserted == 0 && (!outputDetail.equals(waitingReasons.get(ref.job.id)) || IvTaskLog.TRACE_TICKS))
                    IvTaskLog.event(ref.buffer, ref.job, "OUTPUT", transfer.state().name(),
                            "key", entry.getKey().toTagGeneric().toString(), "offered", entry.getValue(),
                            "storable", transfer.storable(), "availableAE", Double.toString(transfer.availableAE()));
            }
            if (inserted == 0) {
                continue;
            }
            IvTaskLog.event(ref.buffer, ref.job, "OUTPUT", "OK", "key", entry.getKey().toTagGeneric().toString(), "offered", entry.getValue(), "inserted", inserted, "left", entry.getValue() - inserted);
            if (inserted == entry.getValue()) iterator.remove(); else entry.setValue(entry.getValue() - inserted);
            ref.buffer.markDirty();
        }
        IvWorkBudget.rotateOutputs(job.pending, initialSize);
        if (job.pending.isEmpty()) {
            job.clearOutputRetry();
            acknowledgeDelivery(ref);
        } else {
            if (!madeProgress) job.deferOutputRetry(gameTick, grid); else job.clearOutputRetry();
            waiting(ref, "gtl_enhancedcore.diagnostic.output", outputDetail != null ? outputDetail
                : Component.translatable("gtl_enhancedcore.diagnostic.output"));
        }
    }
    private void acknowledgeDelivery(Ref ref) {
        if (ref.job.pendingOperations == 0) return;
        ref.job.error = "";
        waitingReasons.remove(ref.job.id);
        ref.job.deliveredOperations = Math.addExact(ref.job.deliveredOperations, ref.job.pendingOperations);
        ref.job.pendingOperations = 0; ref.job.validateAccounting(); ref.buffer.markDirty();
        checks.delivered(ref.job);
        IvTaskLog.event(ref.buffer, ref.job, "BATCH_DELIVERED", "OK", "deliveredOperations", ref.job.deliveredOperations, "totalOperations", ref.job.totalOperations, "remaining", ref.job.remaining);
    }
    private void updateOrderSummary(List<Ref> all, TieredParallelMachine machine) {
        CompoundTag summary = new CompoundTag(); ListTag rows = new ListTag();
        BigInteger left = BigInteger.ZERO, inProgress = BigInteger.ZERO;
        int outputWaiting = 0;
        for (Ref ref : all) {
            IvJob job = ref.job;
            checks.publish(job, job.parallel);
            left = left.add(BigInteger.valueOf(job.remaining)); inProgress = inProgress.add(BigInteger.valueOf(job.parallel));
            if (!job.pending.isEmpty()) outputWaiting++;
            if (rows.size() >= 6) continue;
            CompoundTag row = new CompoundTag(); row.putInt("slot",job.slot+1);
            row.putString("type",job.recipe.recipeType.registryName.toString()); row.putString("recipe",job.recipe.id.toString());
            row.putLong("total",job.totalOperations); row.putLong("remaining",job.remaining); row.putLong("running",job.parallel);
            row.putLong("completed",job.completedOperations); row.putLong("delivered",job.deliveredOperations);
            row.putLong("cancelled",job.cancelledOperations);
            row.putBoolean("waitingOutput",!job.pending.isEmpty()); row.putBoolean("recoveredTail",job.recoveredTail);
            row.putInt("batchPercent",job.active() ? batchPercent(job) : 0); rows.add(row);
            if (!job.error.isEmpty()) row.putString("reason", Component.Serializer.toJson(
                    waitingReasons.getOrDefault(job.id, Component.translatable(job.error))));
        }
        summary.put("orders",rows); summary.putInt("count",all.size()); summary.putInt("active",runningTasks);
        summary.putInt("outputWaiting",outputWaiting); summary.putString("remaining",left.toString()); summary.putString("running",inProgress.toString());
        summary.putBoolean("unlimited",IvMachineScope.unlimited(machine));
        summary.putLong("parallelHatch",IvMachineScope.parallel(machine)); summary.putInt("threads",getMultipleThreads());
        checks.published(summary.getLong("parallelHatch"), summary.getInt("threads"));
        summary.putLong("budget",IvMachineScope.budget(machine)); summary.putLong("eut",currentEUt);
        if (currentGridEUt.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0)
            summary.putString("wideEut", currentGridEUt.toString());
        orderSummary = summary;
    }
    private static int batchPercent(IvJob job) {
        return (int)Math.min(100, (long)job.elapsed*100/Math.max(1,job.duration));
    }
    private void waiting(Ref ref, String reason) {
        waiting(ref, reason, Component.translatable(reason));
    }
    private void waiting(Ref ref, String reason, Component detail) {
        if (!reason.equals(ref.job.error)) IvTaskLog.event(ref.buffer, ref.job, "WAIT", "PAUSED", "reason", reason, "remaining", ref.job.remaining, "inventory", IvTaskLog.stock(ref.job.inventory));
        ref.job.error = reason;
        ref.job.waitingDetail = detail;
        checks.rejected(ref.job, reason);
        ParallelEvents.waiting((TieredParallelMachine) getMachine(), ref.job, reason, detail, ref.buffer);
        waitingReasons.put(ref.job.id, detail);
    }
    private void conditionFailure(Ref ref, GTRecipe.ActionResult condition) {
        Component detail = condition.reason() == null ? null : condition.reason().get();
        waiting(ref, "gtl_enhancedcore.diagnostic.conditions", detail == null ? MachineDiagnostics.text("conditions")
                : Component.translatable("gtl_enhancedcore.diagnostic.condition_detail", detail));
    }
    private Map<AEKey, Long> availableVirtual(Ref ref) {
        return IvBuffers.availableVirtual(ref.buffer, ref.job);
    }
}
