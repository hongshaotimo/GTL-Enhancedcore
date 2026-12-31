package com.gtl.enhancedcore.common.recipe.iv;

import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;

/** One accepted AE dispatch, including all smart-multiplied operations. Owned only by its buffer. */
public final class IvJob {
    /** Optional dispatch provenance. Never consulted by admission, accounting or payment. */
    public com.gtl.enhancedcore.common.ordertrace.DispatchReceipt trace;
    public net.minecraft.network.chat.Component waitingDetail;
    public final UUID id;
    public final int slot;
    public final GTRecipe recipe;
    public final CompoundTag pattern;
    /** Set only by the server-local stock controller. Never inferred from player pattern NBT. */
    public UUID producer;
    public UUID rule;
    public UUID networkOwner;
    public boolean ivGalaxy;
    public BigInteger ivGalaxyEUt = BigInteger.ZERO;
    public final Map<AEKey, Long> inventory;
    public final Map<AEKey, Long> virtual;
    public final Map<AEKey, Long> pending = new LinkedHashMap<>();
    // Provenance only. These counts are ALREADY included in pending and never inserted separately.
    private final Map<AEKey, Long> unusedInputs = new LinkedHashMap<>();
    public final Map<AEKey, Long> completion = new LinkedHashMap<>();
    public long remaining;
    public long totalOperations;
    public long completedOperations;
    public long deliveredOperations;
    public long pendingOperations;
    public long cancelledOperations;
    public boolean cancelled;
    public final Map<AEKey, Long> refunds = new LinkedHashMap<>();
    public boolean recoveredTail;
    public long parallel;
    public long eut;
    public int duration;
    public int elapsed;
    public BigInteger energyLeft = BigInteger.ZERO;
    public BigInteger energyTotal = BigInteger.ZERO;
    public long supplyPower;
    public String error = "";
    public boolean halted;
    // Runtime only; queued orders are checked once until they start or are retired.
    boolean nativeAccountingChecked;
    public String cycle = "";
    /** Transient cooldown after ME rejects an output; retried immediately after any delivered progress. */
    private long outputRetryAfterTick;
    private Object outputRetryGrid;
    /** Native machines persist their exact modified tick requirements with the paid batch. */
    public GTRecipe nativeRecipe;
    public long nativeCapacity;
    public boolean nativeWireless;
    public BigInteger nativeWirelessEUt = BigInteger.ZERO;
    public final IvComputationProgress nativeComputation = new IvComputationProgress();

    public IvJob(int slot, GTRecipe recipe, CompoundTag pattern, Map<AEKey, Long> input,
                 Map<AEKey, Long> virtual, long operations) {
        this(UUID.randomUUID(), slot, recipe, pattern, input, virtual, operations);
    }
    private IvJob(UUID id, int slot, GTRecipe recipe, CompoundTag pattern, Map<AEKey, Long> input,
                  Map<AEKey, Long> virtual, long operations) {
        this.id = id; this.slot = slot; this.recipe = recipe; this.pattern = pattern.copy();
        this.inventory = new LinkedHashMap<>(input); this.virtual = new LinkedHashMap<>(virtual);
        this.remaining = operations;
        this.totalOperations = operations;
    }
    public boolean active() { return parallel > 0; }
    public boolean done() { return remaining == 0 && !active() && pending.isEmpty() && completion.isEmpty() && inventory.isEmpty() && refunds.isEmpty(); }
    public boolean canRetryOutput(long gameTick, Object grid) {
        if (outputRetryGrid != grid) { outputRetryGrid = grid; outputRetryAfterTick = 0; }
        return gameTick >= outputRetryAfterTick;
    }
    public void deferOutputRetry(long gameTick, Object grid) {
        outputRetryGrid = grid;
        outputRetryAfterTick = gameTick + IvWorkBudget.OUTPUT_RETRY_TICKS;
    }
    public void clearOutputRetry() { outputRetryGrid = null; outputRetryAfterTick = 0; }
    /** Stop immediately. Only inventory/refunds and already completed output still belong to the player. */
    public void cancel() {
        validateAccounting();
        Map<AEKey,Long> returned = new LinkedHashMap<>(refunds);
        inventory.forEach((key,count)->returned.merge(key,count,Math::addExact));
        cancelledOperations = Math.addExact(cancelledOperations, Math.addExact(remaining, parallel));
        remaining=0; cancelled=true; refunds.clear(); refunds.putAll(returned); inventory.clear();
        // completion contains rolled, unfinished output, not refundable ingredients.
        completion.clear(); parallel=0; eut=0; duration=0; elapsed=0;
        energyLeft=BigInteger.ZERO; energyTotal=BigInteger.ZERO; supplyPower=0;
        clearOutputRetry();
        nativeRecipe=null; nativeCapacity=0; nativeWireless=false; nativeWirelessEUt=BigInteger.ZERO;
        nativeComputation.reset();
        cycle=""; error=""; halted=false;
        validateAccounting();
    }
    /** Keep unconsumed tools/chance-input leftovers identifiable until the final batch has finished. */
    public void completeBatch() {
        validateAccounting();
        if (!active() || !pending.isEmpty() || pendingOperations != 0)
            throw new IllegalStateException("Cannot complete an inactive or undelivered batch");
        Map<AEKey,Long> output = new LinkedHashMap<>(completion);
        if (remaining == 0) inventory.forEach((key,count)->output.merge(key,count,Math::addExact));
        completedOperations = Math.addExact(completedOperations, parallel);
        if (trace != null) trace.completed();
        pendingOperations = parallel;
        pending.putAll(output); completion.clear(); parallel=0;
        nativeComputation.reset();
        if (remaining == 0) {
            unusedInputs.putAll(inventory);
            inventory.clear();
        }
        validateAccounting();
        com.gtl.enhancedcore.common.materialtrace.MaterialEvents.completed(this);
    }
    public long pendingProduct(AEKey key) {
        return pending.getOrDefault(key, 0L) - unusedInputs.getOrDefault(key, 0L);
    }
    /** Called after a successful transfer, before decrementing pending. Allocate product first. */
    long deliveredProduct(AEKey key, long inserted) {
        long product = Math.min(pendingProduct(key), inserted);
        if (inserted > product) {
            long left = unusedInputs.getOrDefault(key, 0L) - (inserted - product);
            if (left > 0) unusedInputs.put(key, left);
            else unusedInputs.remove(key);
        }
        if (trace != null && product > 0) trace.delivered(key, product);
        com.gtl.enhancedcore.common.materialtrace.MaterialEvents.delivered(this, key, product, inserted - product, 0);
        return product;
    }
    public void validateAccounting() {
        if (remaining < 0 || parallel < 0 || completedOperations < 0 || deliveredOperations < 0 || pendingOperations < 0
                || cancelledOperations < 0 || Math.addExact(Math.addExact(Math.addExact(remaining, parallel), completedOperations),cancelledOperations) != totalOperations
                || deliveredOperations > completedOperations || pendingOperations > completedOperations - deliveredOperations)
            throw new IllegalStateException("订单数量守恒检查失败，已停止加工");
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if(producer!=null){
            tag.putUUID("producer",producer);tag.putUUID("rule",rule);tag.putUUID("networkOwner",networkOwner);
        }
        if (trace != null) trace.save(tag);
        tag.putUUID("id", id); tag.putInt("slot", slot);
        tag.putBoolean("ivGalaxy", ivGalaxy); tag.putString("ivGalaxyEUt", ivGalaxyEUt.toString());
        tag.put("recipe", GTRecipeSerializer.CODEC.encodeStart(NbtOps.INSTANCE, recipe).getOrThrow(false, ignored -> {}));
        tag.putString("recipeId", recipe.id.toString()); tag.put("pattern", pattern.copy());
        tag.put("input", saveStock(inventory)); tag.put("virtual", saveStock(virtual));
        tag.put("pending", saveStock(pending)); tag.put("completion", saveStock(completion));
        if (!unusedInputs.isEmpty()) tag.put("unusedInputs", saveStock(unusedInputs));
        tag.putLong("remaining", remaining); tag.putLong("parallel", parallel); tag.putLong("eut", eut);
        tag.putLong("totalOperations", totalOperations); tag.putLong("completedOperations", completedOperations);
        tag.putLong("deliveredOperations", deliveredOperations); tag.putLong("pendingOperations", pendingOperations);
        tag.putBoolean("recoveredTail", recoveredTail);
        tag.putBoolean("cancelled",cancelled); tag.putLong("cancelledOperations",cancelledOperations); tag.put("refunds",saveStock(refunds));
        tag.putInt("duration", duration); tag.putInt("elapsed", elapsed);
        tag.putString("energyLeft", energyLeft.toString()); tag.putString("error", error); tag.putBoolean("halted", halted); tag.putString("cycle", cycle);
        tag.putString("energyTotal",energyTotal.toString()); tag.putLong("supplyPower",supplyPower);
        if (nativeRecipe != null) tag.put("nativeRecipe", GTRecipeSerializer.CODEC.encodeStart(NbtOps.INSTANCE, nativeRecipe).getOrThrow(false, ignored -> {}));
        tag.putBoolean("nativeWireless", nativeWireless);
        tag.putLong("nativeCapacity", nativeCapacity);
        tag.putString("nativeWirelessEUt", nativeWirelessEUt.toString());
        tag.putLong("nativeComputation", nativeComputation.completed());
        return tag;
    }
    public static IvJob load(CompoundTag tag) {
        if (!tag.hasUUID("id") || !tag.contains("slot", Tag.TAG_INT)
                || !tag.contains("recipe", Tag.TAG_COMPOUND) || !tag.contains("recipeId", Tag.TAG_STRING)
                || !tag.contains("pattern", Tag.TAG_COMPOUND))
            throw new IllegalArgumentException("Incomplete isolated order");
        String[] strings = {"ivGalaxyEUt", "energyLeft", "error", "cycle", "nativeWirelessEUt"};
        for (String key : strings) requireTypeIfPresent(tag, key, Tag.TAG_STRING);
        String[] flags = {"ivGalaxy", "recoveredTail", "cancelled", "nativeWireless", "halted"};
        for (String key : flags) requireTypeIfPresent(tag, key, Tag.TAG_BYTE);
        String[] counters = {"remaining", "parallel", "eut", "totalOperations", "completedOperations",
                "deliveredOperations", "pendingOperations", "cancelledOperations", "duration", "elapsed", "energyTotal",
                "supplyPower", "nativeCapacity", "nativeComputation"};
        for (String key : counters) {
            int type = key.equals("duration") || key.equals("elapsed") ? Tag.TAG_INT
                    : key.equals("energyTotal") ? Tag.TAG_STRING : Tag.TAG_LONG;
            requireTypeIfPresent(tag, key, type);
        }
        if (tag.contains("totalOperations") && (!tag.contains("completedOperations", Tag.TAG_LONG)
                || !tag.contains("deliveredOperations", Tag.TAG_LONG) || !tag.contains("pendingOperations", Tag.TAG_LONG)))
            throw new IllegalArgumentException("Incomplete isolated order totals");
        if (!tag.contains("totalOperations") && (tag.contains("completedOperations") || tag.contains("deliveredOperations")
                || tag.contains("pendingOperations")))
            throw new IllegalArgumentException("Incomplete legacy isolated order totals");
        GTRecipe recipe = GTRecipeSerializer.CODEC.parse(NbtOps.INSTANCE, tag.get("recipe")).getOrThrow(false, ignored -> {});
        recipe.id = new ResourceLocation(tag.getString("recipeId"));
        IvJob job = new IvJob(tag.getUUID("id"), tag.getInt("slot"), recipe, tag.getCompound("pattern"),
                loadStockField(tag, "input"), loadStockField(tag, "virtual"), tag.getLong("remaining"));
        if(tag.contains("producer")){
            job.producer=tag.getUUID("producer");job.rule=tag.getUUID("rule");job.networkOwner=tag.getUUID("networkOwner");
        }
        job.trace = com.gtl.enhancedcore.common.ordertrace.DispatchReceipt.read(tag);
        job.ivGalaxy = tag.getBoolean("ivGalaxy");
        job.ivGalaxyEUt = tag.contains("ivGalaxyEUt") ? new BigInteger(tag.getString("ivGalaxyEUt")) : BigInteger.ZERO;
        if (job.ivGalaxyEUt.signum() < 0) throw new IllegalArgumentException("Invalid stellar IV rate");
        job.pending.putAll(loadStockField(tag, "pending"));
        job.unusedInputs.putAll(loadStockField(tag, "unusedInputs"));
        for (AEKey key : job.unusedInputs.keySet()) if (job.pendingProduct(key) < 0)
            throw new IllegalArgumentException("Excess isolated input return");
        job.completion.putAll(loadStockField(tag, "completion"));
        job.parallel = tag.getLong("parallel"); job.eut = tag.getLong("eut");
        job.cancelled=tag.getBoolean("cancelled"); job.cancelledOperations=tag.getLong("cancelledOperations");
        job.refunds.putAll(loadStockField(tag, "refunds"));
        if (tag.contains("totalOperations")) {
            job.totalOperations = tag.getLong("totalOperations"); job.completedOperations = tag.getLong("completedOperations");
            job.deliveredOperations = tag.getLong("deliveredOperations"); job.pendingOperations = tag.getLong("pendingOperations");
            job.recoveredTail = tag.getBoolean("recoveredTail");
        } else {
            // test1 did not retain previous batch totals. Track only the outstanding tail, without inventing history.
            job.totalOperations = Math.addExact(job.remaining, job.parallel); job.recoveredTail = true;
        }
        job.duration = tag.getInt("duration"); job.elapsed = tag.getInt("elapsed");
        job.energyLeft = new BigInteger(tag.getString("energyLeft")); job.error = tag.getString("error");
        job.energyTotal = tag.contains("energyTotal") ? new BigInteger(tag.getString("energyTotal")) : BigInteger.valueOf(job.eut).multiply(BigInteger.valueOf(job.duration));
        job.supplyPower = tag.getLong("supplyPower");
        if (tag.contains("nativeRecipe")) job.nativeRecipe = GTRecipeSerializer.CODEC.parse(NbtOps.INSTANCE, tag.get("nativeRecipe")).getOrThrow(false, ignored -> {});
        job.nativeWireless = tag.getBoolean("nativeWireless");
        job.nativeCapacity = tag.getLong("nativeCapacity");
        if (job.nativeCapacity < 0) throw new IllegalArgumentException("Invalid native capacity");
        job.nativeWirelessEUt = tag.contains("nativeWirelessEUt") ? new BigInteger(tag.getString("nativeWirelessEUt")) : BigInteger.ZERO;
        job.nativeComputation.restore(tag.getLong("nativeComputation"));
        if (job.nativeWirelessEUt.signum() < 0 || job.nativeWireless && job.nativeRecipe == null)
            throw new IllegalArgumentException("Invalid native wireless ledger");
        job.halted = tag.getBoolean("halted");
        job.cycle = tag.getString("cycle");
        if (job.slot < 0 || job.remaining < 0 || job.parallel < 0 || job.eut < 0 || job.duration < 0 || job.elapsed < 0 || job.energyLeft.signum() < 0)
            throw new IllegalArgumentException("Invalid isolated task counters");
        if (job.energyTotal.signum()<0 || job.energyLeft.compareTo(job.energyTotal)>0 || job.supplyPower<0) throw new IllegalArgumentException("Invalid isolated energy ledger");
        if (job.active() && (job.duration < 1 || !job.pending.isEmpty() || job.energyLeft.compareTo((job.ivGalaxy ? job.ivGalaxyEUt : job.nativeWireless ? job.nativeWirelessEUt : BigInteger.valueOf(job.eut)).multiply(BigInteger.valueOf(job.duration))) > 0)
                || !job.active() && !job.completion.isEmpty()) throw new IllegalArgumentException("Invalid isolated task phase");
        job.validateAccounting();
        return job;
    }
    public static ListTag saveStock(Map<AEKey, Long> stock) {
        ListTag result = new ListTag();
        stock.forEach((key, amount) -> {
            if (amount <= 0) throw new IllegalArgumentException("Nonpositive isolated stock");
            CompoundTag entry = new CompoundTag(); entry.put("key", key.toTagGeneric()); entry.putLong("amount", amount); result.add(entry);
        });
        return result;
    }
    public static Map<AEKey, Long> loadStock(ListTag list) {
        Map<AEKey, Long> result = new LinkedHashMap<>();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            AEKey key = AEKey.fromTagGeneric(entry.getCompound("key")); long amount = entry.getLong("amount");
            if (key == null || amount <= 0) throw new IllegalArgumentException("Unresolvable isolated stock");
            result.merge(key, amount, Math::addExact);
        }
        return result;
    }
    private static Map<AEKey, Long> loadStockField(CompoundTag tag, String field) {
        if (!tag.contains(field)) return new LinkedHashMap<>();
        if (!tag.contains(field, Tag.TAG_LIST)) throw new IllegalArgumentException("Invalid isolated stock list: " + field);
        ListTag list = (ListTag) tag.get(field);
        if (list.size() > 0 && list.getElementType() != Tag.TAG_COMPOUND)
            throw new IllegalArgumentException("Invalid isolated stock entry: " + field);
        for (int index = 0; index < list.size(); index++) {
            CompoundTag entry = list.getCompound(index);
            if (!entry.contains("key", Tag.TAG_COMPOUND) || !entry.contains("amount", Tag.TAG_LONG))
                throw new IllegalArgumentException("Invalid isolated stock record: " + field);
        }
        return loadStock(list);
    }
    private static void requireTypeIfPresent(CompoundTag tag, String key, int type) {
        if (tag.contains(key) && !tag.contains(key, type)) throw new IllegalArgumentException("Invalid isolated order field: " + key);
    }

}
