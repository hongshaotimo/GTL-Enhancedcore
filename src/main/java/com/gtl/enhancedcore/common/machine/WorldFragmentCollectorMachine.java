package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.lowdragmc.lowdraglib.misc.FluidStorage;
import com.lowdragmc.lowdraglib.misc.ItemStackTransfer;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import it.unimi.dsi.fastutil.ints.Int2LongFunction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.gtlcore.gtlcore.api.recipe.ingredient.LongIngredient;

/** The original slots are an extraction window onto recipe output that grows when needed. */
public final class WorldFragmentCollectorMachine extends SimpleTieredMachine {
    private static final int ITEM_WINDOW = 12;
    private static final String EXTRA_TANKS_KEY = "FragmentExtraTanks";
    private TickableSubscription outputRefresh;

    public WorldFragmentCollectorMachine(IMachineBlockEntity holder, int tier, Int2LongFunction tankScaling) {
        super(holder, tier, tankScaling);
    }

    @Override protected NotifiableItemStackHandler createExportItemHandler(Object... args) {
        return new GrowingItems(this);
    }

    @Override protected NotifiableFluidTank createExportFluidHandler(Object... args) {
        return new GrowingFluids(this, tankScalingFunction.get(getTier()));
    }

    @Override public void onLoad() {
        super.onLoad();
        refreshOutputWindowLater();
    }

    @Override public void onUnload() {
        if (outputRefresh != null) {
            outputRefresh.unsubscribe();
            outputRefresh = null;
        }
        super.onUnload();
    }

    @Override public void saveCustomPersistedData(CompoundTag tag, boolean forDrop) {
        super.saveCustomPersistedData(tag, forDrop);
        var tanks = exportFluids.getStorages();
        if (tanks.length > 1) {
            var extra = new ListTag();
            for (int i = 1; i < tanks.length; i++) extra.add(tanks[i].serializeNBT());
            tag.put(EXTRA_TANKS_KEY, extra);
        }
    }

    @Override public void loadCustomPersistedData(CompoundTag tag) {
        super.loadCustomPersistedData(tag);
        ((GrowingFluids) exportFluids).loadExtraTanks(tag.getList(EXTRA_TANKS_KEY, Tag.TAG_COMPOUND));
    }

    private void refreshOutputWindowLater() {
        if (outputRefresh == null && getLevel() != null && !isRemote()
                && (exportItems.getSlots() > ITEM_WINDOW || exportFluids.getTanks() > 1)) {
            outputRefresh = subscribeServerTick(this::refreshOutputWindow);
        }
    }

    private void refreshOutputWindow() {
        int next = ITEM_WINDOW;
        boolean movedItems = false;
        var storage = (GrowingTransfer) exportItems.storage;
        for (int slot = 0; slot < ITEM_WINDOW && next < storage.getSlots(); slot++) {
            if (!storage.getStackInSlot(slot).isEmpty()) continue;
            while (next < storage.getSlots() && storage.getStackInSlot(next).isEmpty()) next++;
            if (next == storage.getSlots()) break;
            var stack = storage.getStackInSlot(next);
            storage.setStackInSlot(next++, ItemStack.EMPTY);
            storage.setStackInSlot(slot, stack);
            movedItems = true;
        }
        boolean trimmedItems = storage.trimEmptyTail();
        if (movedItems || trimmedItems) {
            storage.onContentsChanged();
            markDirty();
        }
        if (exportFluids.getFluidInTank(0).isEmpty()) {
            for (int tank = 1; tank < exportFluids.getTanks(); tank++) {
                var fluid = exportFluids.getFluidInTank(tank);
                if (fluid.isEmpty()) continue;
                exportFluids.setFluidInTank(tank, FluidStack.empty());
                exportFluids.setFluidInTank(0, fluid);
                exportFluids.onContentsChanged();
                break;
            }
        }
        var fluids = (GrowingFluids) exportFluids;
        if (fluids.trimEmptyTail()) fluids.onContentsChanged();
        outputRefresh.unsubscribe();
        outputRefresh = null;
    }

    private static final class GrowingItems extends NotifiableItemStackHandler {
        private final WorldFragmentCollectorMachine owner;

        GrowingItems(WorldFragmentCollectorMachine owner) {
            super(owner, ITEM_WINDOW, IO.OUT, IO.OUT, GrowingTransfer::new);
            this.owner = owner;
        }

        @Override public List<Ingredient> handleRecipeInner(IO io, GTRecipe recipe, List<Ingredient> items,
                String slotName, boolean simulate) {
            if (io != IO.OUT) return items;
            if (simulate) return null;
            var transfer = (GrowingTransfer) storage;
            for (var item : items) {
                var stacks = item.getItems();
                if (stacks.length == 0 || stacks[0].isEmpty()) continue;
                long amount = item instanceof LongIngredient large ? large.getActualAmount() : stacks[0].getCount();
                transfer.store(stacks[0], amount);
            }
            storage.onContentsChanged();
            return null;
        }

        @Override public void onContentsChanged() {
            super.onContentsChanged();
            owner.refreshOutputWindowLater();
        }
    }

    private static final class GrowingTransfer extends ItemStackTransfer {
        private int peakSlots;

        GrowingTransfer(int slots) {
            super(slots);
            setSize(slots);
        }

        @Override public void setSize(int slots) {
            stacks = NonNullList.create();
            stacks.addAll(Collections.nCopies(slots, ItemStack.EMPTY));
            peakSlots = slots;
        }

        boolean trimEmptyTail() {
            int size = stacks.size(), end = size;
            while (end > ITEM_WINDOW && stacks.get(end - 1).isEmpty()) end--;
            if (end == size) return false;
            // Remove only empty tail indices. Release the backing array in batches.
            if (end == ITEM_WINDOW || end <= peakSlots / 2) {
                var compact = NonNullList.<ItemStack>create();
                compact.addAll(stacks.subList(0, end));
                stacks = compact;
                peakSlots = end;
            } else {
                for (int slot = size - 1; slot >= end; slot--) stacks.remove(slot);
            }
            return true;
        }

        void store(ItemStack item, long amount) {
            // GTLCore's output loop snapshots the slot count. Only grow in this recipe-owned path.
            for (int slot = 0; slot < getSlots() && amount > 0; slot++) {
                int count = (int) Math.min(amount, Integer.MAX_VALUE);
                var remaining = insertItem(slot, item.copyWithCount(count), false, false);
                amount -= count - remaining.getCount();
            }
            while (amount > 0) {
                int count = (int) Math.min(amount, getStackLimit(getSlots(), item));
                stacks.add(item.copyWithCount(count));
                amount -= count;
            }
            peakSlots = Math.max(peakSlots, stacks.size());
        }
    }

    private static final class GrowingFluids extends NotifiableFluidTank {
        private final WorldFragmentCollectorMachine owner;
        private final long tankCapacity;
        private FluidStorage[] tanks;

        GrowingFluids(WorldFragmentCollectorMachine owner, long capacity) {
            super(owner, 1, capacity, IO.OUT);
            this.owner = owner;
            tankCapacity = capacity;
            tanks = super.getStorages();
        }

        @Override public FluidStorage[] getStorages() { return tanks; }

        @Override public List<FluidIngredient> handleRecipeInner(IO io, GTRecipe recipe, List<FluidIngredient> fluids,
                String slotName, boolean simulate) {
            if (io != IO.OUT) return fluids;
            if (simulate) return null;
            var additional = new ArrayList<FluidStorage>();
            for (var ingredient : fluids) {
                var stacks = ingredient.getStacks();
                if (stacks.length == 0 || stacks[0].isEmpty()) continue;
                var fluid = stacks[0];
                long amount = ingredient.getAmount();
                for (var tank : tanks) {
                    if (amount == 0) break;
                    amount -= tank.fill(fluid.copy(amount), false, false);
                }
                while (amount > 0) {
                    long stored = Math.min(amount, tankCapacity);
                    var tank = newTank();
                    tank.setFluid(fluid.copy(stored));
                    additional.add(tank);
                    amount -= stored;
                }
            }
            if (!additional.isEmpty()) {
                int start = tanks.length;
                tanks = Arrays.copyOf(tanks, start + additional.size());
                for (int i = 0; i < additional.size(); i++) tanks[start + i] = additional.get(i);
            }
            onContentsChanged();
            return null;
        }

        @Override public void onContentsChanged() {
            super.onContentsChanged();
            owner.markDirty();
            owner.refreshOutputWindowLater();
        }

        private FluidStorage newTank() {
            var tank = new FluidStorage(tankCapacity);
            tank.setOnContentsChanged(this::onContentsChanged);
            return tank;
        }

        boolean trimEmptyTail() {
            // Keep small tails for reuse rather than copy the array on each drain.
            int keep = Math.max(1, tanks.length / 2);
            if (keep == tanks.length || !tanks[keep].getFluid().isEmpty()) return false;
            int end = tanks.length;
            while (end > 1 && tanks[end - 1].getFluid().isEmpty()) end--;
            if (end > keep) return false;
            tanks = Arrays.copyOf(tanks, end);
            return true;
        }

        void loadExtraTanks(ListTag extra) {
            tanks = Arrays.copyOf(super.getStorages(), 1 + extra.size());
            for (int i = 0; i < extra.size(); i++) {
                var tank = newTank();
                tank.deserializeNBT(extra.getCompound(i));
                tanks[i + 1] = tank;
            }
        }
    }
}
