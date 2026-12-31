package com.gtl.enhancedcore.common.patterncut;

import com.gtl.enhancedcore.common.performance.PatternBufferAccess;
import com.gtl.enhancedcore.mixin.gtlcore.PatternCutBufferAccess;
import com.lowdragmc.lowdraglib.misc.FluidStorage;
import com.lowdragmc.lowdraglib.misc.FluidTransferList;
import com.lowdragmc.lowdraglib.misc.ItemStackTransfer;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import com.lowdragmc.lowdraglib.side.fluid.IFluidTransfer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

import java.util.ArrayList;
import java.util.List;

/** Plans a complete additive paste without changing the machine or its existing storage. */
public final class PatternCutPaste {
    private PatternCutPaste() {}

    public static final class Plan {
        private final String reason;
        private final Runnable commit;
        private boolean applied;

        private Plan(String reason, Runnable commit) { this.reason = reason; this.commit = commit; }
        public String reason() { return reason; }
        public boolean ready() { return reason == null; }

        /** Apply once, on the server thread immediately after claiming the source file. */
        public void apply() {
            if (!ready() || applied) throw new IllegalStateException("Paste plan is unavailable");
            applied = true;
            commit.run();
        }
    }

    private record Slot(int index, ItemStack pattern, byte cache, ItemStackTransfer items,
                        FluidTransferList fluids) {}

    // Core reserves slots above the configured capacity. Its cutter visits only the visible prefix.
    static boolean hasVisiblePattern(MEPatternBufferPartMachine buffer) {
        var inventory = buffer.getPatternInventory();
        int usable = PatternBufferAccess.usableSlots(buffer);
        for (int i = 0; i < usable; i++) if (!inventory.getStackInSlot(i).isEmpty()) return true;
        return false;
    }

    public static Plan prepare(MEPatternBufferPartMachine buffer, CompoundTag payload) {
        return prepare(buffer, List.of(payload));
    }

    public static Plan prepare(MEPatternBufferPartMachine buffer, List<CompoundTag> payloads) {
        var access = (PatternCutBufferAccess) buffer;
        var inventory = buffer.getPatternInventory();
        int usable = PatternBufferAccess.usableSlots(buffer);
        List<Slot> slots = new ArrayList<>();
        int next = 0;
        for (CompoundTag payload : payloads) {
            ListTag incoming = payload.getList("patterns", Tag.TAG_COMPOUND);
            if (incoming.isEmpty()) return failed("paste_failed");
            if (incoming.size() > usable - next) return failed("no_capacity");
            for (int i = 0; i < incoming.size(); i++) {
                while (next < usable
                        && (!inventory.getStackInSlot(next).isEmpty()
                        || hasItems(access.enhancedcore$cutItems()[next])
                        || hasFluids(access.enhancedcore$cutFluids()[next]))) next++;
                if (next >= usable) return failed("no_capacity");
                CompoundTag entry = incoming.getCompound(i);
                ItemStack pattern = readItem(entry.getCompound("pattern"));
                if (pattern.isEmpty()) return failed("paste_failed");
                ItemStackTransfer items = itemCopy(access.enhancedcore$cutItems()[next]);
                FluidTransferList fluids = fluidCopy(access.enhancedcore$cutFluids()[next]);
                Merge result = mergeItems(items, entry, "catalystItems");
                if (result != Merge.OK) return failed(result.reason);
                if (entry.contains("catalystFluids") && !entry.contains("catalystFluids", Tag.TAG_COMPOUND))
                    return failed("paste_failed");
                CompoundTag fluidTag = entry.getCompound("catalystFluids");
                if (!fluidTag.isEmpty() && !fluidTag.contains("tanks")) return failed("paste_failed");
                result = mergeFluids(fluids, fluidTag, "tanks");
                if (result != Merge.OK) return failed(result.reason);
                slots.add(new Slot(next++, pattern, entry.getByte("cacheCount"), items, fluids));
            }
        }
        var sharedItems = itemCopy(buffer.getSharedCatalystInventory().storage);
        var circuits = itemCopy(buffer.getSharedCircuitInventory().storage);
        var tanks = fluidCopy(buffer.getSharedCatalystTank());
        for (CompoundTag payload : payloads) {
            Merge result = mergeItems(sharedItems, payload, "sharedCatalystInventory");
            if (result != Merge.OK) return failed(result.reason);
            result = mergeItems(circuits, payload, "sharedCircuitInventory");
            if (result != Merge.OK) return failed(result.reason);
            result = mergeFluids(tanks, payload, "sharedCatalystTank");
            if (result != Merge.OK) return failed(result.reason);
        }
        boolean inheritName = !hasVisiblePattern(buffer) && buffer.getCustomName().isBlank();
        String sourceName = payloads.isEmpty() ? "" : payloads.getFirst().getString("name");
        boolean keepByProduct = access.enhancedcore$keepByProduct()
                || payloads.stream().anyMatch(payload -> payload.getBoolean("keepByProduct"));
        return new Plan(null, () -> {
            for (Slot slot : slots) {
                buffer.getPatternInventory().setStackInSlot(slot.index(), slot.pattern().copy());
                copyItems(slot.items(), access.enhancedcore$cutItems()[slot.index()]);
                copyFluids(slot.fluids(), access.enhancedcore$cutFluids()[slot.index()]);
                access.enhancedcore$cutCacheCounts()[slot.index()] = slot.cache() > 0 ? slot.cache() : 1;
                access.enhancedcore$cutItems()[slot.index()].onContentsChanged();
                access.enhancedcore$cutFluids()[slot.index()].onContentsChanged();
            }
            copyItems(sharedItems, buffer.getSharedCatalystInventory().storage);
            copyItems(circuits, buffer.getSharedCircuitInventory().storage);
            copyFluids(tanks, buffer.getSharedCatalystTank());
            buffer.getSharedCatalystInventory().onContentsChanged();
            buffer.getSharedCircuitInventory().onContentsChanged();
            buffer.getSharedCatalystTank().onContentsChanged();
            if (inheritName) buffer.setCustomName(sourceName);
            access.enhancedcore$keepByProduct(keepByProduct);
            access.enhancedcore$refreshCutByProduct();
            buffer.markDirty();
        });
    }

    private static Plan failed(String reason) {
        return new Plan("gtl_enhancedcore.pattern_cut." + reason, null);
    }

    private static boolean hasItems(ItemStackTransfer items) {
        for (int i = 0; i < items.getSlots(); i++) if (!items.getStackInSlot(i).isEmpty()) return true;
        return false;
    }

    private static boolean hasFluids(IFluidTransfer fluids) {
        for (int i = 0; i < fluids.getTanks(); i++) if (!fluids.getFluidInTank(i).isEmpty()) return true;
        return false;
    }

    private static ItemStackTransfer itemCopy(ItemStackTransfer original) {
        ItemStackTransfer copy = new ItemStackTransfer(original.getSlots()) {
            @Override public int getSlotLimit(int slot) { return original.getSlotLimit(slot); }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return original.isItemValid(slot, stack); }
        };
        copyItems(original, copy);
        return copy;
    }

    private static FluidTransferList fluidCopy(IFluidTransfer original) {
        List<IFluidTransfer> copies = new ArrayList<>();
        for (int i = 0; i < original.getTanks(); i++) {
            int tank = i;
            FluidStorage storage = new FluidStorage(original.getTankCapacity(i), fluid -> original.isFluidValid(tank, fluid));
            storage.setFluid(original.getFluidInTank(i).copy());
            copies.add(storage);
        }
        return new FluidTransferList(copies);
    }

    private enum Merge {
        OK(null), FULL("merge_capacity"), INVALID("paste_failed");
        final String reason;
        Merge(String reason) { this.reason = reason; }
    }

    // NBT getters silently turn a list of the wrong type into an empty list.
    private static boolean compoundList(CompoundTag parent, String key) {
        return parent.get(key) instanceof ListTag list
                && (list.isEmpty() || list.getElementType() == Tag.TAG_COMPOUND);
    }

    private static boolean integer(CompoundTag saved, String key) {
        int type = saved.getTagType(key);
        return type >= Tag.TAG_BYTE && type <= Tag.TAG_LONG;
    }

    private static ItemStack readItem(CompoundTag saved) {
        if (!integer(saved, "Count") || saved.getLong("Count") <= 0) return ItemStack.EMPTY;
        if (saved.contains("tag") && !saved.contains("tag", Tag.TAG_COMPOUND)) return ItemStack.EMPTY;
        ItemStack stack = ItemStack.of(saved);
        return stack.getCount() == saved.getLong("Count") ? stack : ItemStack.EMPTY;
    }

    private static Merge mergeItems(ItemStackTransfer target, CompoundTag parent, String key) {
        if (!parent.contains(key)) return Merge.OK; // Older cuts may omit unused inventories.
        if (!(parent.get(key) instanceof CompoundTag tag)) return Merge.INVALID;
        if (tag.isEmpty()) return Merge.OK;
        if (!compoundList(tag, "Items")) return Merge.INVALID;
        ListTag items = tag.getList("Items", Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            // ItemStackTransfer only serializes occupied slots. A missing registry ID must
            // block the entire group before takeAll, not silently consume this entry.
            ItemStack remainder = readItem(items.getCompound(i));
            if (remainder.isEmpty()) return Merge.INVALID;
            // Fill compatible stacks before using empty slots.
            for (int pass = 0; pass < 2 && !remainder.isEmpty(); pass++)
                for (int slot = 0; slot < target.getSlots() && !remainder.isEmpty(); slot++)
                    if (target.getStackInSlot(slot).isEmpty() == (pass == 1))
                        remainder = target.insertItem(slot, remainder, false, false);
            if (!remainder.isEmpty()) return Merge.FULL;
        }
        return Merge.OK;
    }

    private static Merge mergeFluids(FluidTransferList target, CompoundTag parent, String key) {
        if (!parent.contains(key)) return Merge.OK;
        if (!compoundList(parent, key)) return Merge.INVALID;
        ListTag tanks = parent.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < tanks.size(); i++) {
            CompoundTag saved = tanks.getCompound(i);
            // Unlike item slots, empty fluid tanks are serialized, including in legacy cuts.
            if (saved.isEmpty()) continue;
            if (saved.contains("Tag") && !saved.contains("Tag", Tag.TAG_COMPOUND)) return Merge.INVALID;
            if (!saved.contains("Amount") && saved.getString("FluidName").equals("minecraft:empty")) continue;
            if (!integer(saved, "Amount")) return Merge.INVALID;
            long amount = saved.getLong("Amount");
            if (amount == 0 && !saved.contains("FluidName")) continue;
            ResourceLocation id = ResourceLocation.tryParse(saved.getString("FluidName"));
            if (id == null || id.getPath().isEmpty() || amount < 0) return Merge.INVALID;
            if (amount == 0) continue;
            FluidStack remainder = FluidStack.loadFromTag(saved);
            if (remainder.isEmpty() || remainder.getAmount() != amount) return Merge.INVALID;
            for (int pass = 0; pass < 2 && !remainder.isEmpty(); pass++)
                for (int tank = 0; tank < target.getTanks() && !remainder.isEmpty(); tank++)
                    if (target.getFluidInTank(tank).isEmpty() == (pass == 1)) {
                        long inserted = target.fill(tank, remainder, false, false);
                        remainder = remainder.copy(remainder.getAmount() - inserted);
                    }
            if (!remainder.isEmpty()) return Merge.FULL;
        }
        return Merge.OK;
    }

    private static void copyItems(ItemStackTransfer source, ItemStackTransfer target) {
        for (int i = 0; i < source.getSlots(); i++) target.setStackInSlot(i, source.getStackInSlot(i).copy());
    }

    private static void copyFluids(IFluidTransfer source, IFluidTransfer target) {
        for (int i = 0; i < source.getTanks(); i++) target.setFluidInTank(i, source.getFluidInTank(i).copy());
    }
}
