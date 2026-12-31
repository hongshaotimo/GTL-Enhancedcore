package com.gtl.enhancedcore.common.machine.dt3;

import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import com.gtl.enhancedcore.common.recipe.iv.IvNativeAccess;
import com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.gtlcore.gtlcore.api.machine.ISuspendableMachine;
import org.gtlcore.gtlcore.api.recipe.IGTRecipe;
import org.gtlcore.gtlcore.api.recipe.RecipeCacheStrategy;
import org.gtlcore.gtlcore.api.recipe.RecipeRunner;
import org.gtlcore.gtlcore.api.recipe.chance.LongChanceLogic;

/** The controller owns loose-hatch work only. The native IV engine owns every super-buffer order. */
public final class Dt3Logic extends RecipeLogic {
    private static final int SEARCH_TICKS = 8, SEARCH_QUANTUM = 24;
    private final Dt3Machine forge;
    private final Lane[] lanes = {new Lane(), new Lane(), new Lane()};
    private Dt3Ports ports;
    private int rotation, activeMask, requiredHeat;
    private long lastPaid, ticks;
    private boolean legacyHeld;
    private Dt3Power ivPower;

    Dt3Logic(Dt3Machine forge) {
        super(forge);
        this.forge = forge;
    }

    public int runningMask() { return activeMask; }
    public long lastPaid() { return lastPaid; }
    public long schedulerTicks() { return ticks; }
    int requiredHeat() { return requiredHeat; }

    public record Reading(int lane, String reason, ResourceLocation recipe, int progress, int duration,
                          long eu, long parallel, long paid, long batches) {}

    public Reading inspect(int i) {
        var lane = lanes[i];
        if (lane.iv != null) return lane.iv;
        var job = lane.job;
        return new Reading(i, lane.reason, job == null ? lane.recent : job.id,
                job == null ? 0 : job.elapsed, job == null ? 0 : job.recipe.duration,
                job == null ? 0 : job.eu, job == null ? 0 : job.copies, lane.paid, lane.completed);
    }

    private boolean hasLooseWork() {
        for (var lane : lanes) if (lane.job != null || lane.unreadable != null) return true;
        return false;
    }

    public boolean hasWork() {
        if (legacyHeld || hasLooseWork()) return true;
        // A queued high-temperature job must not prevent the upgrade it needs.
        for (var buffer : IvBuffers.collect(forge))
            for (var job : IvBuffers.jobs(buffer)) if (job.active() || !job.pending.isEmpty()) return true;
        return false;
    }

    void bind(Dt3Ports shared) {
        ports = shared;
        for (int i = 0; i < lanes.length; i++) {
            var lane = lanes[i];
            lane.cooldown = 0;
            lane.reason = idle(i);
            lane.iv = null;
            if (lane.job != null) lane.job.checked = false;
        }
        updateTickSubscription();
    }

    private String idle(int i) { return i == 2 && forge.centralHeat() == 0 ? "cold" : "idle"; }

    void unbind() {
        activeMask = requiredHeat = 0;
        lastPaid = 0;
        ivPower = null;
        ports = null;
        for (var lane : lanes) {
            lane.reason = "unformed";
            lane.iv = null;
        }
    }

    @Override public void updateTickSubscription() {
        if (forge == null || forge.getLevel() == null || forge.isRemote()) return;
        if (forge.isFormed()) subscription = forge.subscribeServerTick(subscription, this::serverTick);
        else if (subscription != null) {
            subscription.unsubscribe();
            subscription = null;
        }
    }

    // Prevent the inherited single-map matcher from starting a second recipe on these ports.
    @Override public void findAndHandleRecipe() {}
    @Override public void setupRecipe(GTRecipe recipe) {}
    @Override public void onRecipeFinish() {}
    @Override public void handleRecipeWorking() {}
    @Override public void interruptRecipe() {}
    @Override public void resetRecipeLogic() {
        if (lanes != null) for (var lane : lanes) lane.cooldown = 0;
    }

    @Override public void inValid() {
        if (forge != null) {
            unbind();
            updateTickSubscription();
            setStatus(Status.IDLE);
        }
    }

    @Override public void serverTick() {
        ticks++;
        lastPaid = 0;
        activeMask = 0;
        if (ports == null || !forge.portsBound() || !forge.isFormed() || !forge.isRecipeLogicAvailable()) {
            for (var lane : lanes) lane.reason = "unformed";
            return;
        }
        var iv = (IvNativeAccess) (Object) this;
        boolean isolated = IvMachineScope.crossRecipeEnabled(forge);
        if (isolated && !hasLooseWork() && !legacyHeld) {
            // RecipeLogic's native IV hook handles binding, admission, cancellation, progress and delivery.
            super.serverTick();
            return;
        }
        if (iv.iv$managed()) {
            iv.iv$managed(false);
            iv.iv$publish(new CompoundTag(), "", null, 0, 0, isWorkingEnabled() ? Status.IDLE : Status.SUSPEND);
            iv.iv$engine().invalidateRuntime();
        }
        if (!isWorkingEnabled() || legacyHeld) {
            for (var lane : lanes) lane.reason = legacyHeld ? "legacy" : "paused";
            if (legacyHeld && isWorkingEnabled()) publish(Status.WAITING);
            return;
        }
        tickLoose(isolated);
    }

    // IV keeps the only order ledger. These hooks supply DT-3's physical limits and read-only display.
    public void beginIvTick() {
        ivPower = null;
        activeMask = requiredHeat = 0;
        lastPaid = 0;
        for (int i = 0; i < lanes.length; i++) {
            lanes[i].iv = null;
            lanes[i].reason = idle(i);
        }
    }

    public int firstFurnace() { return rotation = (rotation + 1) % lanes.length; }

    private Dt3Power currentPower() {
        if (ivPower == null) ivPower = forge.power();
        return ivPower;
    }

    public long inputRate() { return currentPower().rate(); }

    public Dt3Order prepareIv(IvJob job, Map<AEKey, Long> virtual, int extras) {
        return prepareIv(job, virtual, extras, com.gtl.enhancedcore.common.machine.galaxy.GalaxyWirelessEnergyHandler.forMachine(forge));
    }

    public Dt3Order prepareIv(IvJob job, Map<AEKey, Long> virtual, int extras,
            com.gtladd.gtladditions.api.machine.trait.IWirelessNetworkEnergyHandler wireless) {
        if (!supports(job.recipe)) return null;
        java.util.function.Predicate<GTRecipe> fits = scaled -> {
            if (IvRecipeInputs.plan(scaled, job.inventory, virtual, 1) == null) return false;
            IvRecipeInputs.outputs(scaled.outputs);
            return true;
        };
        if (wireless != null) {
            long available = wireless.getMaxAvailableEnergy().max(java.math.BigInteger.ZERO)
                    .min(java.math.BigInteger.valueOf(Long.MAX_VALUE)).longValueExact();
            return Dt3Order.wireless(job.recipe, extras, available, job.remaining, fits);
        }
        return Dt3Order.plan(job.recipe, extras, currentPower(), forge.getOverclockVoltage(), job.remaining, fits);
    }

    public boolean canPayIv(GTRecipe recipe, long payment) {
        var power = currentPower();
        return power.permitsVoltage(Dt3Order.eut(recipe)) && power.canPay(payment);
    }

    public boolean payIv(long amount) {
        var power = currentPower();
        try (var payment = power.pay(amount)) {
            if (payment == null) return false;
            payment.commit();
            lastPaid = power.total();
            return true;
        }
    }

    public void advancedIv(IvJob job, boolean complete) {
        advancedIv(job, complete, job.nativeWireless ? job.nativeWirelessEUt.longValueExact() : job.eut);
    }

    public void advancedIv(IvJob job, boolean complete, long paid) {
        int i = Dt3Machine.laneFor(job.recipe);
        activeMask |= 1 << i;
        var lane = lanes[i];
        if (job.nativeWireless) lastPaid = saturating(lastPaid, paid);
        lane.paid = saturating(lane.paid, paid);
        if (complete) lane.completed = saturating(lane.completed, 1);
        lane.iv = reading(i, job, "working");
    }

    public void observeIv(IvJob job) {
        int i = Dt3Machine.laneFor(job.recipe);
        if (i < 0 || job.cancelled) return;
        var lane = lanes[i];
        if (lane.iv != null && (!job.active() || (activeMask & 1 << i) != 0)) return;
        String reason;
        if (job.halted) reason = "ledger";
        else if (!job.pending.isEmpty()) reason = "output";
        else if (!forge.permits(i, job.recipe)) {
            reason = "temperature";
            requiredHeat = Dt3Machine.temperature(job.recipe);
        } else if (job.error.endsWith(".power") || job.error.endsWith(".voltage")) reason = "power";
        else if (job.error.endsWith(".iv_catalyst")) reason = "catalyst";
        else if (!job.error.isEmpty()) reason = "condition";
        else reason = "ready";
        lane.iv = reading(i, job, reason);
    }

    private Reading reading(int i, IvJob job, String reason) {
        return new Reading(i, reason, job.recipe.id, job.elapsed, job.duration, job.nativeWireless ? job.nativeWirelessEUt.longValueExact() : job.eut,
                job.parallel, lanes[i].paid, lanes[i].completed);
    }

    /** Loose hatches share one inventory. Every admission sees the previous admission's committed changes. */
    private void tickLoose(boolean drainOnly) {
        ports.refreshMirrors();
        var pool = forge.power();
        int extras = forge.parallel() - 1;
        for (var lane : lanes) {
            lane.iv = null;
            if (lane.job != null) extras = Math.max(0, extras - lane.job.shares);
        }
        int first = firstFurnace();
        for (int n = 0; n < lanes.length; n++) {
            int i = (first + n) % lanes.length;
            var lane = lanes[i];
            if (lane.unreadable != null) { lane.reason = "ledger"; continue; }
            var job = lane.job;
            if (job == null || !valid(i, lane, job)) continue;
            if (job.elapsed < job.recipe.duration && !advance(i, lane, job, pool)) continue;
            if (job.elapsed < job.recipe.duration || !flush(lane, job)) continue;
            extras = (int) Math.min(forge.parallel() - 1L, (long) extras + job.shares);
            lane.cooldown = 0;
        }
        lastPaid = pool.total();
        if ((Object) forge instanceof ISuspendableMachine stop && stop.gtlcore$isSuspendAfterFinish()) {
            if (!hasLooseWork()) {
                stop.gtlcore$setSuspendAfterFinish(false);
                setWorkingEnabled(false);
                forge.markDirty();
                return;
            }
        } else if (!drainOnly) {
            for (int n = 0; n < lanes.length; n++) {
                int i = (first + n) % lanes.length;
                var lane = lanes[i];
                if (lane.job != null || lane.unreadable != null || lane.cooldown-- > 0) continue;
                lane.cooldown = SEARCH_TICKS;
                var job = admit(i, lane, extras, pool);
                if (job == null) continue;
                lane.job = job;
                extras -= job.shares;
                lane.reason = "ready";
                lane.recent = job.id;
                forge.markDirty();
            }
        }
        publish(activeMask != 0 ? Status.WORKING : hasLooseWork() ? Status.WAITING : Status.IDLE);
    }

    private void publish(Status state) {
        progress = duration = 0;
        for (var lane : lanes) if (lane.job != null) {
            progress = lane.job.elapsed;
            duration = lane.job.recipe.duration;
            break;
        }
        setStatus(state);
    }

    private boolean valid(int index, Lane lane, Job job) {
        if (!forge.permits(index, job.recipe)) {
            lane.reason = "temperature";
            requiredHeat = Dt3Machine.temperature(job.recipe);
            return false;
        }
        if (!job.checked) {
            var current = Dt3Machine.type(index).getRecipe(getRecipeManager(), job.id);
            if (current == null || !forge.permits(index, current)
                    || Dt3Machine.temperature(current) != Dt3Machine.temperature(job.recipe)) {
                lane.reason = "ledger";
                return false;
            }
            job.checked = true;
        }
        return true;
    }

    private boolean advance(int i, Lane lane, Job job, Dt3Power power) {
        if (!job.recipe.checkConditions(this).isSuccess()) {
            lane.reason = "condition";
            return false;
        }
        if (!power.permitsVoltage(job.voltage) || !power.canPay(job.eu)) {
            lane.reason = "power";
            return false;
        }
        for (var part : ports.parts) if (!part.onWorking(forge)) {
            lane.reason = "condition";
            return false;
        }
        try (var transaction = power.pay(job.eu)) {
            if (transaction == null) { lane.reason = "power"; return false; }
            lane.paid = saturating(lane.paid, job.eu);
            job.elapsed++;
            transaction.commit();
        }
        lane.reason = "working";
        activeMask |= 1 << i;
        forge.markDirty();
        return true;
    }

    private boolean flush(Lane lane, Job job) {
        var left = new Reference2ObjectOpenHashMap<RecipeCapability<?>, List<Object>>();
        job.recipe.outputs.forEach((cap, forms) -> {
            if (!forms.isEmpty()) left.put(cap, new ArrayList<>(forms.stream().map(Content::getContent).toList()));
        });
        if (!left.isEmpty()) {
            var rest = ports.deliver(job.recipe, left);
            job.recipe.outputs.clear();
            rest.forEach((cap, forms) -> {
                if (!forms.isEmpty()) job.recipe.outputs.put(cap, forms.stream()
                        .map(v -> new Content(v, 10_000, 10_000, 0, null, null)).toList());
            });
            forge.markDirty();
            if (!job.recipe.outputs.isEmpty()) { lane.reason = "output"; return false; }
        }
        job.recipe.postWorking(ports);
        for (var part : ports.parts) part.afterWorking(forge);
        lane.job = null;
        lane.reason = "idle";
        lane.completed = saturating(lane.completed, 1);
        forge.markDirty();
        return true;
    }

    private Job admit(int index, Lane lane, int extras, Dt3Power pool) {
        var manager = getRecipeManager();
        var type = Dt3Machine.type(index);
        lane.reason = idle(index);
        if (index == 2) requiredHeat = 0;
        if (lane.recent != null) {
            var recipe = type.getRecipe(manager, lane.recent);
            var ready = recipe == null ? null : consider(index, lane, recipe, extras, pool);
            if (ready != null) return ready;
        }
        var recipes = manager.getAllRecipesFor(type);
        for (int n = 0; n < Math.min(SEARCH_QUANTUM, recipes.size()); n++) {
            GTRecipe recipe = recipes.get(Math.floorMod(lane.cursor++, recipes.size()));
            if (recipe.id.equals(lane.recent)) continue;
            var ready = consider(index, lane, recipe, extras, pool);
            if (ready != null) return ready;
        }
        return null;
    }

    private Job consider(int index, Lane lane, GTRecipe base, int extras, Dt3Power power) {
        if (!supports(base) || !io(IO.IN, base, base.inputs, lane.chances, true)) return null;
        if (!forge.permits(index, base)) {
            lane.reason = "temperature";
            requiredHeat = Dt3Machine.temperature(base);
            return null;
        }
        if (!base.checkConditions(this).isSuccess()) { lane.reason = "condition"; return null; }
        long raw;
        try { raw = Dt3Order.eut(base); }
        catch (ArithmeticException invalid) { lane.reason = "power"; return null; }
        if (!power.permitsVoltage(raw) || !power.canPay(raw)) { lane.reason = "power"; return null; }
        var plan = Dt3Order.plan(base, extras, power, forge.getOverclockVoltage(), Long.MAX_VALUE,
                test -> io(IO.IN, test, test.inputs, lane.chances, true)
                        && io(IO.OUT, test, test.outputs, lane.chances, true));
        if (plan == null) { lane.reason = "output"; return null; }
        var craft = plan.recipe();
        var settlement = craft.copy();
        settlement.data = craft.data.copy();
        var chances = copyChances(lane.chances);
        replace(settlement.outputs, rolled(craft, ports, craft.outputs, chances, false));
        var inputs = rolled(craft, ports, craft.inputs, chances, true);
        replace(settlement.inputs, inputs);
        GTRecipeSerializer.CODEC.encodeStart(NbtOps.INSTANCE, settlement).getOrThrow(false, ignored -> {});
        for (var part : ports.parts) if (!part.beforeWorking(forge)) { lane.reason = "condition"; return null; }
        try (var rollback = ports.rollbackInputs()) {
            craft.preWorking(ports);
            if (!io(IO.IN, craft, inputs, chances, false)) return null;
            rollback.commit();
        }
        lane.chances.clear();
        lane.chances.putAll(chances);
        var job = new Job(settlement, base.id, plan.eut(), raw, plan.shares() - 1, plan.copies());
        job.checked = true;
        return job;
    }

    private boolean io(IO io, GTRecipe recipe, Map<RecipeCapability<?>, List<Content>> contents,
                       Map<RecipeCapability<?>, Object2IntMap<?>> chance, boolean simulate) {
        return RecipeRunner.handle(recipe, io, ports, contents, chance, simulate, RecipeCacheStrategy.NO_CACHE).isSuccess();
    }

    private static boolean supports(GTRecipe recipe) {
        return recipe.duration > 0 && !recipe.data.getBoolean("duration_is_total_cwu")
                && recipe.tickOutputs.values().stream().allMatch(List::isEmpty)
                && recipe.tickInputs.entrySet().stream().allMatch(e -> e.getKey() == EURecipeCapability.CAP || e.getValue().isEmpty())
                && List.of(recipe.inputs, recipe.outputs).stream().allMatch(map -> map.entrySet().stream()
                .allMatch(e -> e.getKey() == ItemRecipeCapability.CAP || e.getKey() == FluidRecipeCapability.CAP || e.getValue().isEmpty()));
    }

    private static long saturating(long a, long b) { return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b; }

    private static void replace(Map<RecipeCapability<?>, List<Content>> target, Map<RecipeCapability<?>, List<Content>> source) {
        target.clear();
        target.putAll(source);
    }

    private static Map<RecipeCapability<?>, List<Content>> rolled(GTRecipe recipe, Dt3Ports ports,
            Map<RecipeCapability<?>, List<Content>> entries, Map<RecipeCapability<?>, Object2IntMap<?>> chance, boolean input) {
        Map<RecipeCapability<?>, List<Content>> next = new IdentityHashMap<>();
        for (var entry : entries.entrySet()) {
            var cap = entry.getKey();
            var fixed = new ArrayList<Content>();
            var trials = new ArrayList<Content>();
            for (var c : entry.getValue()) {
                if (c.chance >= c.maxChance || input && c.chance == 0) fixed.add(c);
                else if (c.chance > 0) trials.add(c);
            }
            if (!trials.isEmpty()) {
                var result = LongChanceLogic.OR.roll(trials, recipe.getType().getChanceFunction(), IGTRecipe.of(recipe).getEuTier(),
                        ports.getChanceTier(), chance.computeIfAbsent(cap, RecipeCapability::makeChanceCache),
                        IGTRecipe.of(recipe).getRealParallels(), cap);
                if (result != null) for (var c : result) fixed.add(new Content(c.content, 10_000, 10_000, 0, c.slotName, c.uiName));
            }
            if (!fixed.isEmpty()) next.put(cap, fixed);
        }
        return next;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Map<RecipeCapability<?>, Object2IntMap<?>> copyChances(Map<RecipeCapability<?>, Object2IntMap<?>> source) {
        Map<RecipeCapability<?>, Object2IntMap<?>> copy = new IdentityHashMap<>();
        source.forEach((cap, values) -> {
            Object2IntMap target = cap.makeChanceCache();
            target.putAll(values);
            copy.put(cap, target);
        });
        return copy;
    }

    CompoundTag saveLanes() {
        var root = new CompoundTag();
        root.putInt("version", 1);
        root.putInt("rotation", rotation);
        root.putBoolean("legacyHeld", legacyHeld);
        var rows = new ListTag();
        for (var lane : lanes) {
            var tag = new CompoundTag();
            tag.putLong("paidEU", lane.paid);
            tag.putLong("batches", lane.completed);
            if (lane.recent != null) tag.putString("recent", lane.recent.toString());
            if (lane.unreadable != null) tag.put("job", lane.unreadable.copy());
            else if (lane.job != null) {
                var job = lane.job;
                var data = new CompoundTag();
                data.put("recipe", GTRecipeSerializer.CODEC.encodeStart(NbtOps.INSTANCE, job.recipe).getOrThrow(false, ignored -> {}));
                data.putString("id", job.id.toString());
                data.putLong("eu", job.eu);
                data.putLong("voltage", job.voltage);
                data.putLong("copies", job.copies);
                data.putInt("shares", job.shares);
                data.putInt("elapsed", job.elapsed);
                tag.put("job", data);
            }
            rows.add(tag);
        }
        root.put("lanes", rows);
        return root;
    }

    void loadLanes(CompoundTag root) {
        rotation = Math.floorMod(root.getInt("rotation"), 3);
        legacyHeld = root.getBoolean("legacyHeld");
        var rows = root.getList("lanes", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(rows.size(), lanes.length); i++) {
            var tag = rows.getCompound(i);
            var lane = lanes[i];
            lane.recent = ResourceLocation.tryParse(tag.getString("recent"));
            lane.paid = Math.max(0, tag.getLong("paidEU"));
            lane.completed = Math.max(0, tag.getLong("batches"));
            lane.job = null;
            lane.unreadable = null;
            if (!tag.contains("job", Tag.TAG_COMPOUND)) continue;
            var data = tag.getCompound("job");
            try {
                var recipe = GTRecipeSerializer.CODEC.parse(NbtOps.INSTANCE, data.get("recipe")).getOrThrow(false, ignored -> {});
                recipe.id = Objects.requireNonNull(ResourceLocation.tryParse(data.getString("id")));
                var job = new Job(recipe, recipe.id, data.getLong("eu"), data.getLong("voltage"),
                        data.getInt("shares"), data.getLong("copies"));
                job.elapsed = data.getInt("elapsed");
                if (!supports(recipe) || recipe.getType() != Dt3Machine.type(i) || job.eu < 0 || job.voltage < 0
                        || job.shares < 0 || job.copies <= 0 || job.elapsed < 0 || job.elapsed > recipe.duration
                        || Dt3Order.eut(recipe) != job.eu) throw new IllegalStateException("Invalid DT-3 batch");
                lane.job = job;
            } catch (RuntimeException invalid) {
                lane.unreadable = data.copy();
                lane.reason = "ledger";
            }
        }
    }

    @Override public void loadCustomPersistedData(CompoundTag tag) {
        super.loadCustomPersistedData(tag);
        if (lastRecipe != null && duration > 0 && (!isIdle() || progress > 0) && !((IvNativeAccess) (Object) this).iv$managed())
            legacyHeld = true;
    }

    private static final class Lane {
        final Map<RecipeCapability<?>, Object2IntMap<?>> chances = new IdentityHashMap<>();
        String reason = "idle";
        Job job;
        Reading iv;
        CompoundTag unreadable;
        ResourceLocation recent;
        int cursor, cooldown;
        long paid, completed;
    }

    private static final class Job {
        final GTRecipe recipe;
        final ResourceLocation id;
        final long eu, voltage, copies;
        final int shares;
        int elapsed;
        boolean checked;

        Job(GTRecipe recipe, ResourceLocation id, long eu, long voltage, int shares, long copies) {
            this.recipe = recipe;
            this.id = id;
            this.eu = eu;
            this.voltage = voltage;
            this.shares = shares;
            this.copies = copies;
        }
    }
}
