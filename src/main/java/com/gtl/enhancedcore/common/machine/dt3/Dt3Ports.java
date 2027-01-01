package com.gtl.enhancedcore.common.machine.dt3;

import com.google.common.collect.HashBasedTable;
import com.google.common.collect.Table;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtladd.gtladditions.common.machine.trait.FastNotifiableInputFluidTank;
import com.gtladd.gtladditions.common.machine.trait.FastNotifiableInputItemStack;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.trait.FluidHandlerProxyRecipeTrait;
import com.gregtechceu.gtceu.api.machine.trait.IRecipeHandlerTrait;
import com.gregtechceu.gtceu.api.machine.trait.ItemHandlerProxyRecipeTrait;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.integration.ae2.machine.feature.IGridConnectedMachine;
import com.lowdragmc.lowdraglib.side.fluid.IFluidTransfer;
import com.lowdragmc.lowdraglib.side.item.IItemTransfer;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceSet;
import it.unimi.dsi.fastutil.objects.ReferenceSets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.gtlcore.gtlcore.api.machine.trait.IRecipeCapabilityMachine;
import org.gtlcore.gtlcore.api.machine.trait.IRecipeHandlePart;
import org.gtlcore.gtlcore.api.machine.trait.MEIORecipeHandlePart;
import org.gtlcore.gtlcore.api.machine.trait.MEPart.IMEFilterIOPartMachine;
import org.gtlcore.gtlcore.api.machine.trait.MEPart.IMEPatternPartMachine;
import org.gtlcore.gtlcore.api.machine.trait.MEPatternRecipeHandlePart;
import org.gtlcore.gtlcore.api.machine.trait.RecipeHandlePart;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferProxyPartMachine;

/** One live set of hatch handlers shared by all furnace jobs, including the sealed-center layout. */
final class Dt3Ports implements IRecipeCapabilityHolder, IRecipeCapabilityMachine {
    final List<IMultiPart> parts = new ArrayList<>();
    private final Table<IO, RecipeCapability<?>, List<IRecipeHandler<?>>> proxy = HashBasedTable.create();
    private final List<MEPatternRecipeHandlePart> patterns = new ArrayList<>();
    private final Map<MEPatternBufferProxyPartMachine, MEPatternBufferPartMachineBase> mirrors = new IdentityHashMap<>();
    private final List<MEIORecipeHandlePart<?>> exports = new ArrayList<>();
    private final Dt3Machine machine;
    private RecipeHandlePart input;
    private RecipeHandlePart output;

    Dt3Ports(Dt3Machine machine) {
        this.machine = machine;
    }

    // Rebinding a mirror does not necessarily rebuild the structure.
    void refreshMirrors() {
        for (var entry : mirrors.entrySet()) {
            if (entry.getKey().getBuffer() != entry.getValue()) {
                build();
                return;
            }
        }
    }

    private static List<IRecipeHandlerTrait<?>> leaves(IMultiPart port) {
        Set<IRecipeHandlerTrait<?>> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        List<IRecipeHandlerTrait<?>> unique = new ArrayList<>();
        for (var handler : port.getRecipeHandlers()) flatten(handler, visited, unique);
        return unique;
    }

    private static void flatten(IRecipeHandlerTrait<?> handler, Set<IRecipeHandlerTrait<?>> visited,
                                List<IRecipeHandlerTrait<?>> unique) {
        if (!visited.add(handler) || handler.getHandlerIO() == IO.NONE) return;
        if (handler instanceof ItemHandlerProxyRecipeTrait items) {
            for (var target : items.getHandlers()) flatten(target, visited, unique);
        } else if (handler instanceof FluidHandlerProxyRecipeTrait fluids) {
            for (var target : fluids.getHandlers()) flatten(target, visited, unique);
        } else {
            unique.add(handler);
        }
    }

    void build() {
        proxy.clear();
        patterns.clear();
        mirrors.clear();
        exports.clear();
        List<IRecipeHandler<?>> ins = new ArrayList<>();
        List<IRecipeHandler<?>> outs = new ArrayList<>();
        Set<IRecipeHandlerTrait<?>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        parts.sort(Comparator.comparingLong(p -> p.self().getPos().asLong()));
        Set<Object> sources = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Object> stores = Collections.newSetFromMap(new IdentityHashMap<>());
        for (IMultiPart port : parts) {
            if (port instanceof MEPatternBufferProxyPartMachine mirror) {
                var target = mirror.getBuffer();
                mirrors.put(mirror, target);
                if (target == null) continue;
                port = target;
            }
            if (!sources.add(port)) continue;
            // An opaque legacy proxy cannot prove ownership of its backing inventory.
            if (port instanceof com.gregtechceu.gtceu.integration.ae2.machine.MEPatternBufferProxyPartMachine) continue;
            // IV exclusively owns stock, delivery and recovery for a super assembly.
            if (IvBuffers.compatible(port)) continue;
            if (port instanceof IMEPatternPartMachine pattern) {
                var handle = MEPatternRecipeHandlePart.of(pattern);
                patterns.add(handle);
                if (pattern.getMETrait().getIO() == IO.BOTH) exports.add(handle);
                continue;
            }
            if (port instanceof IMEFilterIOPartMachine filter && filter.getMETrait().getIO() == IO.OUT) {
                exports.add(MEIORecipeHandlePart.of(filter));
                continue;
            }
            for (var handler : leaves(port)) {
                var cap = handler.getCapability();
                if (!seen.add(handler) || cap != ItemRecipeCapability.CAP && cap != FluidRecipeCapability.CAP) continue;
                if (handler instanceof NotifiableItemStackHandler items && !stores.add(items.storage)) continue;
                if (handler instanceof NotifiableFluidTank fluids) {
                    boolean overlap = false;
                    for (var tank : fluids.getStorages()) if (stores.contains(tank)) overlap = true;
                    if (overlap) continue;
                    for (var tank : fluids.getStorages()) stores.add(tank);
                }
                IO io = handler.getHandlerIO();
                var handlers = proxy.get(io, cap);
                if (handlers == null) {
                    handlers = new ArrayList<>();
                    proxy.put(io, cap, handlers);
                }
                handlers.add(handler);
                if (io == IO.IN || io == IO.BOTH) ins.add(handler);
                if (io == IO.OUT || io == IO.BOTH) outs.add(handler);
            }
        }
        sortMEOutput();
        proxy.values().forEach(list -> list.sort(IRecipeHandler.ENTRY_COMPARATOR));
        input = new RecipeHandlePart(ins);
        output = new RecipeHandlePart(outs);
    }

    Reference2ObjectOpenHashMap<RecipeCapability<?>, List<Object>> deliver(GTRecipe recipe,
            Reference2ObjectOpenHashMap<RecipeCapability<?>, List<Object>> initial) {
        var rest = output.handleRecipe(IO.OUT, recipe, initial, false);
        for (var handler : exports) {
            if (rest.isEmpty()) break;
            rest = handler.meHandleOutput(rest, false);
        }
        return rest;
    }

    Rollback rollbackInputs() {
        List<Runnable> steps = new ArrayList<>();
        for (IMultiPart part : parts) {
            if (part.self() instanceof IGridConnectedMachine || part instanceof IMEPatternPartMachine) continue;
            for (var handler : leaves(part)) {
                if (handler.getHandlerIO() == IO.OUT) continue;
                // ADD's infinity hatch implements the transfer interfaces but deliberately
                // throws in both snapshot methods. Its item counts live in the long map,
                // while its fluid stacks are mutated in place during a debit.
                if (handler instanceof FastNotifiableInputItemStack items) {
                    var stock = items.getItemStorage();
                    var snapshot = stock.clone();
                    steps.add(() -> {
                        stock.clear();
                        stock.putAll(snapshot);
                        items.onContentsChanged();
                    });
                } else if (handler instanceof FastNotifiableInputFluidTank fluids) {
                    var stock = fluids.getFluidStorage();
                    var snapshot = stock.stream().map(stack -> stack.copy()).toList();
                    steps.add(() -> {
                        stock.clear();
                        stock.addAll(snapshot);
                        fluids.onContentsChanged();
                    });
                } else if (handler instanceof IItemTransfer items) {
                    var snapshot = items.createSnapshot();
                    steps.add(() -> items.restoreFromSnapshot(snapshot));
                } else if (handler instanceof IFluidTransfer fluids) {
                    var snapshot = fluids.createSnapshot();
                    steps.add(() -> fluids.restoreFromSnapshot(snapshot));
                }
            }
        }
        return new Rollback(steps);
    }

    @Override
    public Table<IO, RecipeCapability<?>, List<IRecipeHandler<?>>> getCapabilitiesProxy() {
        return this.proxy;
    }

    @Override
    public int getChanceTier() {
        return this.machine.getChanceTier();
    }

    @Override
    public List<RecipeHandlePart> getNormalRecipeHandlePart(IO io) {
        return io == IO.OUT ? List.of(this.output) : List.of(this.input);
    }

    @Override
    public RecipeHandlePart getSharedRecipeHandlePart() {
        return this.input;
    }

    @Override
    public List<MEPatternRecipeHandlePart> getMEPatternRecipeHandleParts() {
        return patterns;
    }

    @Override
    public List<MEIORecipeHandlePart<?>> getMEOutputRecipeHandleParts() {
        return this.exports;
    }

    @Override
    public boolean emptyRecipeHandlePart() {
        return this.parts.isEmpty();
    }

    @Override
    public boolean emptyHandlePart() {
        return this.parts.isEmpty();
    }

    @Override
    public void tryAddAndActiveMERhp(MEPatternRecipeHandlePart part, GTRecipe r, int slot) {
    }

    @Override
    public void sortMEOutput() {
        this.exports.sort(MEIORecipeHandlePart.COMPARATOR);
    }

    @Override
    public IRecipeHandlePart getActiveRecipeHandle(GTRecipe r) {
        return null;
    }

    @Override
    public Iterator<IRecipeHandlePart> getAllCachedRecipeHandlesIter(GTRecipe r) {
        return Collections.emptyIterator();
    }

    @Override
    public ReferenceSet<IRecipeHandlePart> getAllCachedRecipeHandles(GTRecipe r) {
        return ReferenceSets.emptySet();
    }

    @Override
    public void tryAddAndActiveRhp(GTRecipe r, IRecipeHandlePart part) {
    }

    @Override
    public void upDate() {
    }

    @Override
    public boolean isDistinct() {
        return false;
    }

    @Override
    public void setDistinct(boolean value) {
    }

    static final class Rollback implements AutoCloseable {
        private final List<Runnable> steps;
        private boolean commit;

        Rollback(List<Runnable> steps) {
            this.steps = steps;
        }

        void commit() {
            this.commit = true;
        }

        @Override
        public void close() {
            if (!this.commit) {
                for (int i = this.steps.size() - 1; i >= 0; --i) {
                    steps.get(i).run();
                }
            }
        }
    }
}


