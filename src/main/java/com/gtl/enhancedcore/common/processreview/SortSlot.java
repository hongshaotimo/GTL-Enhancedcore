package com.gtl.enhancedcore.common.processreview;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.mixin.gtlcore.PatternCutBufferAccess;
import com.gtl.enhancedcore.mixin.processreview.*;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Detached physical contents. These contain no live handler, order, grid, controller or proxy reference. */
record SortSlot(CompoundTag data,List<GTRecipe> cached,boolean active) {
    private static SlotProgramAccess access(MEPatternBufferPartMachine b,int slot) {
        Object[] internal=b.getInternalInventory();
        return (SlotProgramAccess)internal[slot];
    }
    static boolean busy(Object slot) {
        var access=(SlotProgramAccess)slot;
        return ((IvSlotAccess)slot).iv$hasStock() || !access.enhancedcore$inFlightItems().isEmpty()
                || !access.enhancedcore$inFlightFluids().isEmpty() || access.enhancedcore$inFlightProgram()>=0;
    }
    static SortSlot read(MEPatternBufferPartMachine b,int slot) {
        var a=(PatternCutBufferAccess)b;
        var cache=(BufferSortAccess)b;
        var tag=new CompoundTag();
        var stack=b.getPatternInventory().getStackInSlot(slot);
        if (!stack.isEmpty()) tag.put("pattern",stack.save(new CompoundTag()));
        var items=a.enhancedcore$cutItems()[slot];
        var fluids=a.enhancedcore$cutFluids()[slot];
        var solids=new ListTag();
        var liquids=new ListTag();
        for(int i=0;i<items.getSlots();i++) {
            var item=items.getStackInSlot(i);
            if (!item.isEmpty()) {
                var nbt=new CompoundTag();
                nbt.putInt("i",i);nbt.putInt("count",item.getCount());
                nbt.put("item",item.copyWithCount(1).save(new CompoundTag()));
                solids.add(nbt);
            }
        }
        for(int i=0;i<fluids.getTanks();i++) {
            var fluid=fluids.getFluidInTank(i);
            if (!fluid.isEmpty()) {
                var nbt=new CompoundTag();
                nbt.putInt("i",i);nbt.put("fluid",fluid.saveToTag(new CompoundTag()));
                liquids.add(nbt);
            }
        }
        tag.put("items",solids); tag.put("fluids",liquids);
        tag.putInt("program",access(b,slot).enhancedcore$localProgramCache().getCircuitCache());
        tag.putByte("limit",a.enhancedcore$cutCacheCounts()[slot]);
        var recipes=cache.enhancedcore$recipeCache().get(slot);
        return new SortSlot(tag,recipes==null?List.of():List.copyOf(recipes),cache.enhancedcore$recipeCached()[slot]);
    }
    boolean empty() { return !data.contains("pattern"); }
    int program() { return data.getInt("program"); }
    int fixed() { return items().size()+fluids().size(); }
    boolean preset() { return fixed()>0 || program()>=0 || data.getByte("limit")!=1 || active || !cached.isEmpty(); }
    ItemStack pattern() { return empty()?ItemStack.EMPTY:ItemStack.of(data.getCompound("pattern")); }
    private ListTag items() { return data.getList("items",Tag.TAG_COMPOUND); }
    private ListTag fluids() { return data.getList("fluids",Tag.TAG_COMPOUND); }
    private static ItemStack item(CompoundTag entry) {
        var item=ItemStack.of(entry.getCompound("item"));
        item.setCount(entry.getInt("count"));
        return item;
    }
    private static FluidStack fluid(CompoundTag entry) { return FluidStack.loadFromTag(entry.getCompound("fluid")); }

    boolean fits(MEPatternBufferPartMachine b,int slot) {
        var a=(PatternCutBufferAccess)b;
        var items=a.enhancedcore$cutItems()[slot];
        var fluids=a.enhancedcore$cutFluids()[slot];
        if (program() < -1 || program()>32 || data.getByte("limit")<1) return false;
        if (!empty() && (pattern().getCount()!=1 || !b.getPatternInventory().isItemValid(slot,pattern()))) return false;
        var positions=new HashSet<Integer>();
        for (var tag:items()) {
            var entry=(CompoundTag)tag;
            int i=entry.getInt("i"); var item=item(entry);
            if (i<0 || i>=items.getSlots() || !positions.add(i) || item.isEmpty() || item.getCount()>items.getSlotLimit(i)
                    || !items.isItemValid(i,item)) return false;
        }
        positions.clear();
        for (var tag:fluids()) {
            var entry=(CompoundTag)tag;
            int i=entry.getInt("i"); var fluid=fluid(entry);
            if (i<0 || i>=fluids.getTanks() || !positions.add(i) || fluid.isEmpty() || fluid.getAmount()>fluids.getTankCapacity(i)
                    || !fluids.isFluidValid(i,fluid)) return false;
        }
        return true;
    }

    /** LDLib's setters do not notify. Install the complete permutation before announcing any changed slot. */
    void install(MEPatternBufferPartMachine b,int slot) {
        var a=(PatternCutBufferAccess)b;
        var items=a.enhancedcore$cutItems()[slot];
        var fluids=a.enhancedcore$cutFluids()[slot];
        b.getPatternInventory().setStackInSlot(slot,pattern());
        for(int i=0;i<items.getSlots();i++) items.setStackInSlot(i,ItemStack.EMPTY);
        for(int i=0;i<fluids.getTanks();i++) fluids.setFluidInTank(i,FluidStack.empty());
        for (var tag:items()) {
            var entry=(CompoundTag)tag;
            items.setStackInSlot(entry.getInt("i"),item(entry));
        }
        for (var tag:fluids()) {
            var entry=(CompoundTag)tag;
            fluids.setFluidInTank(entry.getInt("i"),fluid(entry));
        }
        a.enhancedcore$cutCacheCounts()[slot]=data.getByte("limit");
    }
    void refresh(MEPatternBufferPartMachine b,int slot) {
        var cache=(BufferSortAccess)b;
        var manager=access(b,slot).enhancedcore$localProgramCache();
        manager.clearAllCaches();
        ((IvBufferMethods)b).iv$patternChanged(slot);
        cache.enhancedcore$itemsChanged(slot);
        cache.enhancedcore$fluidsChanged(slot);
        if (program()>=0) manager.setCircuitCache(program());
        else manager.clearCircuitCache();
        if (cached.isEmpty()) cache.enhancedcore$recipeCache().remove(slot);
        else cache.enhancedcore$recipeCache().put(slot,new ObjectLinkedOpenHashSet<>(cached));
        cache.enhancedcore$recipeCached()[slot]=active;
    }
}
