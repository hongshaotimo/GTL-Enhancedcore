package com.gtl.enhancedcore.common.recipe.iv;

import appeng.api.crafting.*;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.CWURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gtl.enhancedcore.common.machine.TieredParallelMachine;
import com.gtl.enhancedcore.common.performance.PatternBufferAccess;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockPartControllerPositionsAccessor;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;
import org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata;
import org.gtlcore.gtlcore.common.data.GTLItems;
import org.gtlcore.gtlcore.common.item.VirtualIngredientBehavior;
import org.gtlcore.gtlcore.integration.ae2.graph.GraphDispatchContext;

/** Runtime guards are deliberately instance-local; no global current-controller or recipe cache. */
public final class IvBuffers {
    private static final Set<ResourceLocation> CONTROLLERS = Set.of(
            new ResourceLocation("gtl_enhancedcore:plasma_machine_tool"),
            new ResourceLocation("gtl_enhancedcore:hadron_catalytic_refinery"),
            new ResourceLocation("gtl_enhancedcore:quantum_mass_spectrum_array"),
            new ResourceLocation("gtl_enhancedcore:superconducting_fusion_assembler"),
            new ResourceLocation("gtl_enhancedcore:universal_joint_factory"),
            new ResourceLocation("gtl_enhancedcore:hydrothermal_leaching_complex"));
    public static final String SAVE_KEY = "gtl_enhancedcore_iv_tasks";
    public static final String ROUTE_KEY = "gtl_enhancedcore_iv_route";
    public static final int MAX_QUEUED_DISPATCHES = 4096; // Does not limit the long amount in a dispatch.
    private IvBuffers() {}

    public static IvBufferState state(Object buffer) {
        return IvBufferRegistry.compatible(buffer) ? ((IvBufferAccess)buffer).iv$getState() : null;
    }
    public static boolean compatible(Object buffer) { return IvBufferRegistry.compatible(buffer); }
    public static List<MEPatternBufferPartMachine> collect(com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine) {
        // Part membership changes during client structure synchronization. It is a
        // server-owned input, not a model-render query (including Embeddium workers).
        if (machine.isRemote()) return List.of();
        List<MEPatternBufferPartMachine> buffers = null;
        for (var part : machine.getParts()) {
            if (!compatible(part)) continue;
            if (buffers == null) buffers = new ArrayList<>(2);
            buffers.add((MEPatternBufferPartMachine) part);
        }
        return buffers == null ? List.of() : List.copyOf(buffers);
    }

    /** The server checks mode repeatedly during a work tick. Stop at the
     * first isolated buffer without making a list or retaining stale parts. */
    static boolean hasIsolatedBuffer(WorkableMultiblockMachine machine) {
        if (machine.isRemote()) return false;
        for (var part : machine.getParts()) {
            if (compatible(part) && isolated((MEPatternBufferPartMachine) part)) return true;
        }
        return false;
    }

    public static boolean supportsPassive(ResourceLocation id) {
        return CONTROLLERS.contains(id) || (IvMachineScope.nativeTarget(id) &&
                com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().enhanceOriginalMachines());
    }
    public static boolean targetController(Object controller) {
        return controller instanceof TieredParallelMachine machine && CONTROLLERS.contains(machine.getDefinition().getId())
                || IvMachineScope.nativeTarget(controller);
    }
    public static boolean isolated(MEPatternBufferPartMachineBase buffer) {
        IvBufferState state = state(buffer);
        if (state == null) return false;
        if(buffer.isRemote() && ((IvBufferAccess)buffer).iv$isDedicatedDisplay())return true;
        if (state.dedicated()) return true;
        return hasTargetController(buffer);
    }
    private static IMultiController loadedController(ServerLevel level, BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null && chunk.getBlockEntity(pos) instanceof IMachineBlockEntity holder
                && holder.getMetaMachine() instanceof IMultiController controller) return controller;
        return null;
    }
    /** Input scans need just a boolean. Avoid a temporary list and never load another chunk. */
    private static boolean hasTargetController(MEPatternBufferPartMachineBase buffer) {
        if (!(buffer.getLevel() instanceof ServerLevel level)) {
            for (var controller : buffer.getControllers()) if (targetController(controller)) return true;
            return false;
        }
        for (var pos : ((MultiblockPartControllerPositionsAccessor) buffer).enhancedcore$getControllerPositions()) {
            var controller = loadedController(level, pos);
            if (controller != null && targetController(controller)) return true;
        }
        return false;
    }
    /** AE may query patterns while chunks are unloading; never load a controller chunk here. */
    private static List<IMultiController> loadedControllers(MEPatternBufferPartMachineBase buffer) {
        if (!(buffer.getLevel() instanceof ServerLevel level)) return buffer.getControllers();
        List<IMultiController> controllers = new ArrayList<>();
        for (var pos : ((MultiblockPartControllerPositionsAccessor) buffer).enhancedcore$getControllerPositions()) {
            var controller = loadedController(level, pos);
            if (controller != null) controllers.add(controller);
        }
        return controllers;
    }
    private static boolean controllersLoaded(MEPatternBufferPartMachineBase buffer) {
        if (!(buffer.getLevel() instanceof ServerLevel level)) return true;
        return ((MultiblockPartControllerPositionsAccessor) buffer).enhancedcore$getControllerPositions().stream()
                .allMatch(pos -> level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null);
    }
    public static String ownerKey(WorkableMultiblockMachine machine) {
        return machine.getLevel().dimension().location() + "/" + machine.getPos().asLong() + "/" + machine.getDefinition().getId();
    }
    public static List<IvJob> jobs(MEPatternBufferPartMachine buffer) {
        var state = state(buffer);
        return state == null ? List.of() : state.jobs;
    }
    public static WorkableMultiblockMachine controller(MEPatternBufferPartMachineBase buffer) {
        if (!controllersLoaded(buffer)) return null;
        var controllers = loadedControllers(buffer);
        if (controllers.size() != 1 || !targetController(controllers.get(0))
                || !(controllers.get(0) instanceof WorkableMultiblockMachine machine) || !machine.isFormed()) return null;
        if (!buffer.getBoundProxyPositions().isEmpty()) return null;
        return machine;
    }
    public static boolean bind(MEPatternBufferPartMachine buffer, WorkableMultiblockMachine machine) {
        IvBufferState state = state(buffer);
        if (state == null || !state.healthy()) return false;
        if (((IvBufferAccess)buffer).iv$isFoaEnabled()) return rejectBind(buffer, "gtl_enhancedcore.diagnostic.iv_foa");
        if (controller(buffer) != machine) return rejectBind(buffer, "gtl_enhancedcore.diagnostic.iv_exclusive");
        String key = ownerKey(machine);
        if (!state.owner.isEmpty() && !state.owner.equals(key)) return rejectBind(buffer, "gtl_enhancedcore.diagnostic.iv_owner");
        if (state.owner.isEmpty()) {
            Object[] slots = buffer.getInternalInventory();
            for (Object slot : slots) if (((IvSlotAccess)slot).iv$hasStock()) {
                return rejectBind(buffer, "gtl_enhancedcore.diagnostic.iv_stock");
            }
            if (PatternBufferAccess.hasPendingOutputs(buffer)) return rejectBind(buffer, "gtl_enhancedcore.diagnostic.iv_old_output");
            state.owner = key; state.refreshNeeded = true; buffer.markDirty();
            IvTaskLog.event(buffer, null, "BIND", "OK", "threads", IvMachineScope.threads(machine), "parallel", IvMachineScope.parallel(machine));
        }
        ((IvBufferAccess)(Object)buffer).iv$syncDedicated(true);
        refresh(buffer); return true;
    }
    /** Retain the published signature for integrations compiled before the compatibility API. */
    public static boolean bind(com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine buffer,
                               WorkableMultiblockMachine machine) {
        return bind((MEPatternBufferPartMachine) buffer, machine);
    }
    private static boolean rejectBind(MEPatternBufferPartMachineBase buffer, String reason) {
        IvBufferState state = state(buffer);
        if (!reason.equals(state.message)) IvTaskLog.event(buffer, null, "BIND", "WAIT", "reason", reason,
                "controllers", loadedControllers(buffer).stream().map(c -> c.self().getDefinition().getId() + "@" + c.self().getPos().toShortString()).toList(),
                "proxies", buffer.getBoundProxyPositions().stream().map(Object::toString).toList());
        state.message = reason; return false;
    }
    public static void refresh(MEPatternBufferPartMachineBase buffer) {
        IvBufferState state = state(buffer);
        if (!buffer.isRemote() && state != null && state.dedicated() && state.healthy() && state.jobs.isEmpty()
                && controllersLoaded(buffer) && !hasTargetController(buffer)) {
            state.owner = ""; state.refreshNeeded = true; buffer.markDirty();
        }
        if (state != null && state.refreshNeeded && buffer instanceof IvBufferMethods methods) {
            state.refreshNeeded = false; methods.iv$refreshPatterns();
            ICraftingProvider.requestUpdate(buffer.getMainNode());
        }
    }
    public static IPatternDetails routedPattern(MEPatternBufferPartMachine buffer, int slot, ItemStack original, IPatternDetails processed) {
        if (processed == null || !isolated(buffer)) return processed;
        IvBufferState state = state(buffer);
        if (state == null || !state.dedicated() || !state.healthy()) return null;
        ItemStack definition = processed.getDefinition().toStack();
        CompoundTag route = new CompoundTag(); route.putUUID("buffer", state.identity); route.putInt("slot", slot);
        route.put("original", original.save(new CompoundTag()));
        definition.getOrCreateTag().put(ROUTE_KEY, route);
        return PatternDetailsHelper.decodePattern(definition, buffer.getLevel());
    }
    public static Map<AEKey, Long> virtual(MEPatternBufferPartMachine buffer, int slot) {
        Map<AEKey, Long> result = slotVirtual(buffer, slot);
        sharedCatalysts(buffer).forEach((key, amount) -> addCatalyst(result, key, amount));
        return result;
    }
    private static Map<AEKey, Long> slotVirtual(MEPatternBufferPartMachine buffer, int slot) {
        Object[] slots = buffer.getInternalInventory();
        Map<AEKey, Long> result = new LinkedHashMap<>(((IvSlotAccess)slots[slot]).iv$virtualStock());
        ItemStack circuit = buffer.getCircuitForRecipe(slot);
        if (!circuit.isEmpty()) result.put(AEItemKey.of(circuit), 1L);
        return result;
    }
    /** Return -1 for no free slot and -2 when no free slot satisfies the fixed inputs.
     * Check shared stock only once. Dedicated material and circuit stay bound to their own slot. */
    public static int passiveSlot(MEPatternBufferPartMachine buffer, GTRecipe recipe) {
        var inv = buffer.getPatternInventory();
        var current = state(buffer);
        var shared = sharedCatalysts(buffer);
        boolean complete = IvRecipeInputs.plan(recipe, Map.of(), shared, 0) != null;
        int missing = -1;
        for (int i = 0; i < inv.getSlots(); i++) {
            if (!inv.getStackInSlot(i).isEmpty() || current.occupied(i)) continue;
            if (complete) return i;
            missing = -2;
            var local = slotVirtual(buffer, i);
            if (local.isEmpty()) continue;
            shared.forEach((key, value) -> addCatalyst(local, key, value));
            if (IvRecipeInputs.plan(recipe, Map.of(), local, 0) != null) return i;
        }
        return missing;
    }
    /** Physical catalysts remain in this buffer, never in a task's saved inventory or virtual tokens. */
    public static Map<AEKey, Long> sharedCatalysts(MEPatternBufferPartMachine buffer) {
        Map<AEKey, Long> result = new LinkedHashMap<>();
        if (!isolated(buffer)) return result;
        var items = buffer.getSharedCatalystInventory();
        for (int i = 0; i < items.getSlots(); i++) {
            ItemStack stack = items.getStackInSlot(i);
            if (!stack.isEmpty()) addCatalyst(result, AEItemKey.of(stack), stack.getCount());
        }
        var fluids = buffer.getSharedCatalystTank();
        for (int i = 0; i < fluids.getTanks(); i++) {
            var stack = fluids.getFluidInTank(i);
            if (!stack.isEmpty()) addCatalyst(result, IvRecipeInputs.fluidKey(stack), stack.getAmount());
        }
        return result;
    }
    private static void addCatalyst(Map<AEKey, Long> target, AEKey key, long amount) {
        if (amount > 0) target.merge(key, amount, (a, b) -> a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b);
    }
    public static Map<AEKey, Long> availableVirtual(MEPatternBufferPartMachine buffer, IvJob job) {
        Map<AEKey, Long> result = slotVirtual(buffer, job.slot);
        result.keySet().removeIf(IvBuffers::isCircuit);
        sharedCatalysts(buffer).forEach((key, amount) -> addCatalyst(result, key, amount));
        return IvPatternAdmission.virtualStock(result, job.virtual, IvBuffers::isCircuit);
    }
    private static Map<AEKey, Long> virtualToken(AEKey key) {
        if (!(key instanceof AEItemKey item) || !GTLItems.VIRTUAL_INGREDIENT.isIn(item.toStack())) return Map.of();
        ItemStack wrapper = item.toStack();
        return IvPatternAdmission.<AEKey>token(VirtualIngredientBehavior.payloadItemKey(wrapper),
                VirtualIngredientBehavior.payloadFluidKey(wrapper), IvBuffers::isCircuit);
    }
    private static Map<AEKey, Long> declaredCircuits(MEPatternBufferPartMachine buffer, ItemStack original) {
        IPatternDetails pattern = PatternDetailsHelper.decodePattern(original, buffer.getLevel());
        if (pattern == null) throw new IllegalArgumentException("原始样板无法解码");
        Map<AEKey, Long> result = new LinkedHashMap<>();
        for (var input : pattern.getInputs()) {
            GenericStack[] possible = input.getPossibleInputs();
            if (possible.length != 1) throw new IllegalArgumentException("样板输入必须有确定身份");
            AEKey key = possible[0].what();
            if (isCircuit(key)) result.put(key, 1L);
            virtualToken(key).forEach((payload, amount) -> { if (isCircuit(payload)) result.put(payload, 1L); });
        }
        return result;
    }
    /** Decode only this installed pattern. No call to push, no recipe or input cache mutation. */
    public record Reference(Map<AEKey,Long> inputs,Map<AEKey,Long> fixed,Map<AEKey,Long> outputs,
                            Set<ResourceLocation> types) {}
    public static Reference reference(MEPatternBufferPartMachine buffer,int slot) {
        var stack=buffer.getPatternInventory().getStackInSlot(slot);
        if(stack.isEmpty())return null;
        var details=PatternDetailsHelper.decodePattern(stack,buffer.getLevel());
        if(details==null)return null;
        Map<AEKey,Long> actual=new LinkedHashMap<>(),outputs=new LinkedHashMap<>();
        var fixed=IvPatternAdmission.circuits(slotVirtual(buffer,slot),declaredCircuits(buffer,stack),IvBuffers::isCircuit);
        for(var input:details.getInputs()){
            var options=input.getPossibleInputs();
            if(options.length!=1||input.getMultiplier()<=0)return null;
            var key=options[0].what();
            if(key instanceof AEItemKey item&&GTLItems.VIRTUAL_INGREDIENT.isIn(item.toStack()))fixed.putAll(virtualToken(key));
            else if(!isCircuit(key))actual.merge(key,input.getMultiplier(),Math::addExact);
        }
        for(var out:details.getOutputs())outputs.merge(out.what(),out.amount(),Math::addExact);
        return new Reference(actual,fixed,outputs,IvExoticPatternTypes.forReference(buffer, PatternQuickUploadMetadata.readRecipeTypeIds(stack)));
    }
    public static boolean push(MEPatternBufferPartMachine buffer, IPatternDetails details, KeyCounter[] holders) {
        IvBufferState state = state(buffer);
        if (state == null) return false;
        WorkableMultiblockMachine machine = controller(buffer);
        String request = UUID.randomUUID().toString();
        IvTaskLog.event(buffer, null, "RECEIVE", "BEGIN", "request", request, "inputGroups", holders.length);
        if (machine == null) return reject(buffer, details, request, "gtl_enhancedcore.diagnostic.iv_exclusive");
        if (IvMachineScope.addConcurrent(machine.getRecipeLogic()))
            return reject(buffer, details, request, "gtl_enhancedcore.diagnostic.iv_add_concurrent");
        if (!bind(buffer, machine)) return reject(buffer, details, request, state.message);
        if (!state.accepting) return reject(buffer,details,request,"gtl_enhancedcore.diagnostic.iv_off");
        if (!buffer.getMainNode().isActive()) return reject(buffer, details, request, "gtl_enhancedcore.diagnostic.iv_ae");
        if (state.jobs.size() >= MAX_QUEUED_DISPATCHES) return reject(buffer, details, request, "gtl_enhancedcore.diagnostic.iv_queue");
        try {
            CompoundTag definition = details.getDefinition().getTag();
            if (definition == null || !definition.contains(ROUTE_KEY)) return reject(buffer, details, request, "gtl_enhancedcore.diagnostic.iv_route");
            CompoundTag route = definition.getCompound(ROUTE_KEY);
            int slot = route.getInt("slot");
            if (!route.hasUUID("buffer") || !state.identity.equals(route.getUUID("buffer"))
                    || slot < 0 || slot >= PatternBufferAccess.usableSlots(buffer))
                return reject(buffer, details, request, "gtl_enhancedcore.diagnostic.iv_changed");
            ItemStack original = buffer.getPatternInventory().getStackInSlot(slot);
            if (!route.getCompound("original").equals(original.save(new CompoundTag()))) return reject(buffer, details, request, "gtl_enhancedcore.diagnostic.iv_changed");
            IPatternDetails current = ((IvBufferMethods)(Object)buffer).iv$realPattern(slot, original);
            if (current == null || !current.equals(details)) return reject(buffer, details, request, "gtl_enhancedcore.diagnostic.iv_changed");
            Map<AEKey, Long> received = new LinkedHashMap<>();
            for (KeyCounter holder : holders) for (var entry : holder) {
                if (entry.getLongValue() <= 0) throw new IllegalArgumentException("投料数量无效");
                received.merge(entry.getKey(), entry.getLongValue(), Math::addExact);
            }
            Map<AEKey, Long> unit = new LinkedHashMap<>();
            for (var input : details.getInputs()) {
                GenericStack[] possible = input.getPossibleInputs();
                if (possible.length != 1) throw new IllegalArgumentException("样板输入必须有确定身份");
                unit.merge(possible[0].what(), input.getMultiplier(), Math::addExact);
            }
            // The route/current-pattern checks above bind this synchronous GRAPH call to this buffer.
            boolean graphDispatch = GraphDispatchContext.active() && GraphDispatchContext.selectedInputs() != null;
            long dispatched = graphDispatch ? GraphDispatchContext.operations() : IvDispatchContext.operations(buffer, details);
            long multiplier = IvPatternAdmission.dispatchMultiplier(unit, received, dispatched, IvBuffers::isCircuit,
                    key -> graphDispatch && key instanceof AEItemKey item
                            && GTLItems.VIRTUAL_INGREDIENT.isIn(item.toStack())
                            && VirtualIngredientBehavior.isMarked(item.toStack())
                            && !VirtualIngredientBehavior.canonicalStack(item.toStack()).isEmpty());
            IvTaskLog.event(buffer, null, "VALIDATE_DISPATCH", "OK", "request", request, "slot", slot, "multiplier", multiplier, "received", IvTaskLog.stock(received));
            Map<AEKey, Long> intrinsicVirtual = IvPatternAdmission.circuits(slotVirtual(buffer, slot),
                    declaredCircuits(buffer, original), IvBuffers::isCircuit);
            // GTL virtual ingredient tokens belong to this dispatch, not the old slot's cumulative inventory.
            for (AEKey key : new ArrayList<>(received.keySet())) if (key instanceof AEItemKey item && GTLItems.VIRTUAL_INGREDIENT.isIn(item.toStack())) {
                intrinsicVirtual.putAll(virtualToken(key));
                received.remove(key); unit.remove(key);
            }
            Set<ResourceLocation> types = IvExoticPatternTypes.forOrder(machine, buffer, PatternQuickUploadMetadata.readRecipeTypeIds(original));
            Map<AEKey, Long> expected = new LinkedHashMap<>();
            for (GenericStack output : details.getOutputs()) expected.merge(output.what(), output.amount(), Math::addExact);
            Map<AEKey, Long> virtual = IvPatternAdmission.virtualStock(virtual(buffer, slot), intrinsicVirtual, IvBuffers::isCircuit);
            List<GTRecipe> matches = new ArrayList<>();
            Map<GTRecipe, Long> scales = new IdentityHashMap<>();
            for (var type : IvExoticChemical.recipeTypes(machine, buffer)) {
                if (!IvPatternAdmission.allowsType(types, type.registryName)) continue;
                for (GTRecipe recipe : IvDispatchRecipes.candidates(machine.getLevel(), type, expected)) {
                    if (!supported(recipe, machine)) continue;
                    long scale = IvRecipeInputs.patternOperations(recipe, unit, virtual, expected);
                    if (scale > 0) { matches.add(recipe); scales.put(recipe, scale); }
                }
            }
            IvTaskLog.event(buffer, null, "MATCH_RECIPE", matches.size() == 1 ? "OK" : "MISS", "request", request,
                    "types", types.stream().map(Object::toString).toList(), "matches", matches.stream().map(recipe -> recipe.id.toString()).toList(),
                    "virtual", IvTaskLog.stock(virtual), "sharedCatalysts", IvTaskLog.stock(sharedCatalysts(buffer)),
                    "patternInputs", IvTaskLog.stock(unit), "declaredOutputs", IvTaskLog.stock(expected));
            if (matches.size() != 1) return reject(buffer, details, request, matches.isEmpty()
                    ? "gtl_enhancedcore.diagnostic.iv_match" : "gtl_enhancedcore.diagnostic.iv_ambiguous");
            GTRecipe recipe = matches.getFirst();
            long scale = scales.get(recipe);
            long operations = Math.multiplyExact(scale, multiplier);
            IvTaskLog.event(buffer, null, "SIZE_ORDER", "OK", "request", request, "recipe", recipe.id.toString(),
                    "basis", IvRecipeInputs.hasConsumedInputs(recipe) ? "PHYSICAL_INPUTS" : "INPUT_FREE_OUTPUT_RATIO",
                    "operationsPerPattern", scale, "dispatchMultiplier", multiplier, "operations", operations,
                    "declaredOutputs", IvTaskLog.stock(expected));
            var acceptedJob = new IvJob(slot, recipe.copy(), original.save(new CompoundTag()), received, intrinsicVirtual, operations);
            acceptedJob.save();
            var acceptedStock = IvTaskLog.stock(received);
            buffer.markDirty();
            state.jobs.add(acceptedJob); state.message = ""; state.recordRefusal(-1);
            com.gtl.enhancedcore.common.ordertrace.DispatchBook.accepted(buffer, machine, details, acceptedJob);
            com.gtl.enhancedcore.common.parallelcheck.ParallelSignals.accepted(machine, buffer, acceptedJob, dispatched, multiplier, scale);
            IvTaskLog.event(buffer, acceptedJob, "ACCEPT", "OK", "request", request, "operations", operations,
                    "queueSize", state.jobs.size(), "input", acceptedStock);
            return true;
        } catch (RuntimeException failure) {
            state.message = "gtl_enhancedcore.diagnostic.iv_receive";
            com.gtl.enhancedcore.common.ordertrace.DispatchBook.refused(buffer, state.message);
            rememberSlot(buffer,details); IvTaskLog.error(buffer, null, "RECEIVE", failure); return false;
        }
    }
    /** Retain the published signature for integrations compiled before the compatibility API. */
    public static boolean push(com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine buffer,
                               IPatternDetails details, KeyCounter[] holders) {
        return push((MEPatternBufferPartMachine) buffer, details, holders);
    }
    private static void rememberSlot(MEPatternBufferPartMachine buffer, IPatternDetails details) {
        IvBufferState state = state(buffer);
        state.recordRefusal(-1);
        // Early refusals (power, offline, queue or disabled) happen before an order exists.
        // Show only the server route bound to this buffer. Never trust a slot supplied by another buffer.
        try {
            var tag = details.getDefinition().getTag();
            if (tag == null) return;
            var route = tag.getCompound(ROUTE_KEY);
            if (!route.hasUUID("buffer") || !route.getUUID("buffer").equals(state.identity)
                    || !route.contains("slot", net.minecraft.nbt.Tag.TAG_INT)) return;
            int slot = route.getInt("slot");
            if (slot >= 0 && slot < PatternBufferAccess.usableSlots(buffer)) state.recordRefusal(slot);
        } catch (RuntimeException ignored) {
            // A malformed external pattern cannot override the original rejection.
        }
    }
    private static boolean reject(MEPatternBufferPartMachine buffer, IPatternDetails details, String request, String reason) {
        reject(buffer, request, reason);
        rememberSlot(buffer, details);
        return false;
    }
    private static boolean reject(MEPatternBufferPartMachineBase buffer, String request, String reason) {
        IvBuffers.state(buffer).message = reason;
        com.gtl.enhancedcore.common.ordertrace.DispatchBook.refused(buffer, reason);
        IvTaskLog.event(buffer, null, "REJECT", "NO_INPUT_ACCEPTED", "request", request, "reason", reason);
        return false;
    }
    public static boolean isCircuit(AEKey key) { return key instanceof AEItemKey item && IntCircuitBehaviour.isIntegratedCircuit(item.toStack()); }
    /** Includes GTCEu's converted vanilla recipes alongside directly registered GT recipes. */
    public static List<GTRecipe> recipes(net.minecraft.world.level.Level level, GTRecipeType type) {
        var recipes = new LinkedHashMap<ResourceLocation, GTRecipe>();
        level.getRecipeManager().getAllRecipesFor(type).forEach(recipe -> recipes.put(recipe.id, recipe));
        type.getProxyRecipes().values().forEach(proxy -> proxy.forEach(recipe -> recipes.putIfAbsent(recipe.id, recipe)));
        return List.copyOf(recipes.values());
    }
    public static boolean supported(GTRecipe recipe, WorkableMultiblockMachine machine) {
        return recipe.ingredientActions.isEmpty() && recipe.tickOutputs.isEmpty()
                && recipe.inputs.keySet().stream().allMatch(cap -> cap == ItemRecipeCapability.CAP || cap == FluidRecipeCapability.CAP)
                && recipe.outputs.keySet().stream().allMatch(cap -> cap == ItemRecipeCapability.CAP || cap == FluidRecipeCapability.CAP)
                && recipe.tickInputs.keySet().stream().allMatch(cap -> cap == EURecipeCapability.CAP
                || IvMachineScope.nativeTarget(machine) && cap == CWURecipeCapability.CAP);
    }

}
