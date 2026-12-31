package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.SortData.Result;
import appeng.api.networking.crafting.ICraftingProvider;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.performance.PatternBufferAccess;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.mixin.processreview.BufferRouteAccess;
import java.util.*;
import net.minecraft.nbt.*;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** One server-thread transaction. Never materialize an item outside its own block or refund an active slot. */
final class SortTransaction {
    private SortTransaction() {}
    static Result apply(BufferSorting state,SortPlan plan) {
        var guard=state.guard(false);
        if (guard!=Result.PREVIEW) return guard;
        if (!plan.same(new SortPlan(state,plan.options))) return Result.CHANGED;
        var before=plan.moves(true);
        var after=plan.moves(false);
        if (before.isEmpty()) return Result.COMPLETE;
        if (!before.keySet().equals(after.keySet())) return Result.FAULT;
        for (var entry:after.entrySet()) if (!entry.getValue().fits(state.buffer,entry.getKey())) return Result.FAULT;
        var journal=new ListTag();
        for(var entry:before.entrySet()) {
            var row=new CompoundTag();
            row.putInt("slot",entry.getKey());row.put("before",entry.getValue().data().copy());
            row.put("after",after.get(entry.getKey()).data().copy());
            journal.add(row);
        }
        if ((guard=state.guard(false))!=Result.PREVIEW) return guard;
        state.writing=true;
        state.recovery=journal;
        try {
            install(state.buffer,after);
            state.recovery=new ListTag();
            return Result.COMPLETE;
        } catch (RuntimeException failure) {
            GTLEnhancedcore.LOGGER.warn("Restoring pattern permutation at {}",state.buffer.getPos(),failure);
            try {
                install(state.buffer,before);
                state.recovery=new ListTag();
                return Result.FAILED;
            } catch (RuntimeException failed) {
                checkpoint(state);
                GTLEnhancedcore.LOGGER.error("Retained pattern sort recovery journal at {}",state.buffer.getPos(),failed);
                return Result.RECOVER;
            }
        } finally {
            state.writing=false;
            state.remember();
            state.buffer.markDirty();
        }
    }
    /** Retry only the exact physical state observed when rollback stopped. Never reconstruct from an edited slot. */
    private static void checkpoint(BufferSorting state) {
        for (var tag:state.recovery) {
            var entry=(CompoundTag)tag;
            entry.remove("halted");
            try { entry.put("halted",SortSlot.read(state.buffer,entry.getInt("slot")).data()); }
            catch (RuntimeException unreadable) {
                GTLEnhancedcore.LOGGER.warn("Unreadable paused pattern slot at {}",state.buffer.getPos(),unreadable);
            }
        }
    }

    static Result recover(BufferSorting state) {
        var guard=state.guard(true);
        if (guard!=Result.PREVIEW) return guard;
        if (state.recovery.isEmpty()) return Result.CHANGED;
        var before=new LinkedHashMap<Integer,SortSlot>();
        var slots=new HashSet<Integer>();
        var changes=new HashMap<CompoundTag,Integer>();
        var level=(net.minecraft.server.level.ServerLevel)state.buffer.getLevel();
        var pinned=RouteBook.get(level.getServer()).protectedSlots(level.dimension().location().toString(),state.buffer.getPos(),state.size());
        for (var element:state.recovery) {
            var entry=(CompoundTag)element;
            int i=entry.getInt("slot");
            if (i<0 || i>=state.size() || !slots.add(i) || !entry.contains("before") || !entry.contains("after"))
                return Result.FAULT;
            if (pinned.get(i) || !entry.contains("halted",Tag.TAG_COMPOUND) ||
                    !SortSlot.read(state.buffer,i).data().equals(entry.getCompound("halted"))) return Result.CHANGED;
            changes.merge(entry.getCompound("before"),1,Integer::sum);
            changes.merge(entry.getCompound("after"),-1,Integer::sum);
            var image=new SortSlot(entry.getCompound("before"),List.of(),false);
            if (!image.fits(state.buffer,i)) return Result.FAULT;
            before.put(i,image);
        }
        if (changes.values().stream().anyMatch(count->count!=0)) return Result.FAULT;
        state.writing=true;
        try {
            install(state.buffer,before);
            state.recovery=new ListTag();state.pending=false;state.revision++;
            return Result.COMPLETE;
        } catch (RuntimeException failed) { checkpoint(state);return Result.RECOVER; }
        finally { state.writing=false;state.remember();state.buffer.markDirty(); }
    }
    private static void install(MEPatternBufferPartMachine b,Map<Integer,SortSlot> contents) {
        PatternBufferAccess.run(b, () -> {
            contents.forEach((slot,image)->image.install(b,slot));
            contents.forEach((slot,image)->image.refresh(b,slot));
        });
        var methods=(IvBufferMethods)b;
        var actual=((BufferRouteAccess)b).enhancedcore$patternsBySlot();
        for(var entry:contents.entrySet()) {
            int slot=entry.getKey();
            var expected=entry.getValue();
            var current=actual.get(slot);
            if (!expected.equals(SortSlot.read(b,slot)) || expected.empty()!=(current==null)
                    || current!=null && !current.equals(methods.iv$realPattern(slot,expected.pattern())))
                throw new IllegalStateException("Slot or routing changed at "+slot);
        }
        ICraftingProvider.requestUpdate(b.getMainNode());
        GridGeneration.changed(b.getMainNode().getGrid());
        b.markDirty();
    }
}
