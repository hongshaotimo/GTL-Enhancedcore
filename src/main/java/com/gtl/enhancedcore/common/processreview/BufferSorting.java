package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.SortData.*;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockPartControllerPositionsAccessor;
import com.gtl.enhancedcore.mixin.processreview.BufferSortAccess;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.*;

/** Physical super-buffer preferences and one coalesced, unload-safe deferred request per machine. */
public final class BufferSorting {
    public interface Holder { BufferSorting enhancedcore$sorting(); }
    private static final String KEY="EnhancedSuperSort";
    private static final Map<BufferSorting,Integer> QUEUE=new WeakHashMap<>();
    static final class Options {
        Mode mode=Mode.PRODUCT;
        boolean descending,auto,compact=true;
        BitSet locked=new BitSet();
        Options copy() {
            var o=new Options();
            o.mode=mode;o.descending=descending;o.auto=auto;o.compact=compact;o.locked=(BitSet)locked.clone();
            return o;
        }
    }
    final MESuperPatternBufferPartMachine buffer;
    private final BitSet occupied=new BitSet();
    Options options=new Options();
    boolean pending,writing;
    int revision;
    ListTag recovery=new ListTag();

    public BufferSorting(MESuperPatternBufferPartMachine buffer) { this.buffer=buffer; }
    static BufferSorting of(Object b) { return ((Holder)b).enhancedcore$sorting(); }
    static boolean blocked(Object b) {
        return b instanceof Holder h && (h.enhancedcore$sorting().writing || !h.enhancedcore$sorting().recovery.isEmpty());
    }
    int size() {
        return Math.min(buffer.getPatternInventory().getSlots(),((BufferSortAccess)(Object)buffer).enhancedcore$usableSlots());
    }
    public static void invalidate(MEPatternBufferPartMachine b) {
        if (b.getLevel() instanceof ServerLevel && (!(b instanceof Holder h) || !h.enhancedcore$sorting().writing)
                && b.getMainNode()!=null) GridGeneration.changed(b.getMainNode().getGrid());
    }
    public void changed(int slot) {
        if (writing || !(buffer.getLevel() instanceof ServerLevel) || slot<0 || slot>=size()) return;
        invalidate(buffer);
        boolean has=!buffer.getPatternInventory().getStackInSlot(slot).isEmpty();
        if (has && !occupied.get(slot) && options.auto) {
            pending=true;enqueue(12);buffer.markDirty();
        }
        occupied.set(slot,has);
    }
    private void enqueue(int delay) {
        if (buffer.getLevel() instanceof ServerLevel level)
            QUEUE.put(this,level.getServer().getTickCount()+delay);
    }
    void remember() {
        occupied.clear();
        for (int i=0;i<size();i++) if (!buffer.getPatternInventory().getStackInSlot(i).isEmpty()) occupied.set(i);
    }
    public void loaded() {
        if (!(buffer.getLevel() instanceof ServerLevel)) return;
        remember();
        if (pending && options.auto) enqueue(40);
    }
    public void save(CompoundTag tag,boolean drop) {
        var data=new CompoundTag();
        data.putString("mode",options.mode.name());
        data.putBoolean("descending",options.descending);data.putBoolean("compact",options.compact);
        data.putBoolean("auto",options.auto);data.putLongArray("locked",options.locked.toLongArray());
        data.putBoolean("pending",pending);
        if (!recovery.isEmpty()) data.put("interrupted",recovery.copy());
        tag.put(KEY,data);
    }
    public void load(CompoundTag tag) {
        var data=tag.getCompound(KEY);
        options=new Options();revision++;
        try { options.mode=Mode.valueOf(data.getString("mode")); }
        catch(IllegalArgumentException ignored) { options.mode=Mode.PRODUCT; }
        options.descending=data.getBoolean("descending");options.auto=data.getBoolean("auto");
        options.compact=!data.contains("compact") || data.getBoolean("compact");
        options.locked=BitSet.valueOf(data.getLongArray("locked"));
        pending=options.auto && data.getBoolean("pending");
        recovery=data.getList("interrupted",Tag.TAG_COMPOUND).copy();
    }
    void configure(Options next,boolean sorted) {
        options=next.copy();revision++;
        if (!options.auto || sorted) { pending=false;QUEUE.remove(this); }
        remember();buffer.markDirty();
    }

    boolean permitted(ServerPlayer player) {
        return buffer.getLevel()==player.serverLevel() && player.distanceToSqr(buffer.getPos().getCenter())<=64
                && ReviewAccess.mayRead(player,InteractionHand.MAIN_HAND,player.serverLevel(),buffer.getPos())
                && ReviewAccess.machine(player.serverLevel(),buffer.getPos())==buffer && !player.isRemoved()
                && player.containerMenu.stillValid(player);
    }
    private static boolean working(ServerLevel level,Object part) {
        for (var pos:((MultiblockPartControllerPositionsAccessor)part).enhancedcore$getControllerPositions()) {
            var controller=ReviewAccess.machine(level,pos);
            if (!(controller instanceof WorkableMultiblockMachine m) || m.getRecipeLogic().isWorking()) return true;
        }
        return false;
    }
    Result guard(boolean restoring) {
        if (!(buffer.getLevel() instanceof ServerLevel level) || ReviewAccess.machine(level,buffer.getPos())!=buffer)
            return Result.CHANGED;
        if (writing || ReviewScanner.writing(buffer)
                || com.gtl.enhancedcore.common.item.PatternGeneratorTransfer.writing(level.getBlockEntity(buffer.getPos())))
            return Result.WRITING;
        if (!restoring && !recovery.isEmpty()) return Result.RECOVER;
        var node=buffer.getMainNode();
        var grid=node.getGrid();
        if (grid==null || !node.isActive()) return Result.OFFLINE;
        for (var cpu:grid.getCraftingService().getCpus()) if (cpu.isBusy()) return Result.CPU;
        if (buffer.isBusy() || !buffer.getBuffer().isEmpty() || !buffer.widePending().isEmpty()) return Result.STOCK;
        var state=IvBuffers.state(buffer);
        if (state!=null && (!state.healthy() || !state.jobs.isEmpty() || state.refreshNeeded
                || state.dedicated() && (!state.accepting || IvBuffers.controller(buffer)==null))) return Result.JOB;
        if (working(level,buffer)) return Result.BUSY;
        for (var pos:buffer.getBoundProxyPositions())
            if (!(ReviewAccess.machine(level,pos) instanceof MEPatternBufferProxyPartMachine proxy)
                    || !buffer.getPos().equals(proxy.getBufferPos()) || working(level,proxy)) return Result.BUSY;
        for (Object slot:buffer.getInternalInventory()) if (SortSlot.busy(slot)) return Result.STOCK;
        return Result.PREVIEW;
    }
    static void stop() { QUEUE.clear(); }
    static void tick(MinecraftServer server) {
        if (QUEUE.isEmpty()) return;
        int tick=server.getTickCount();
        BufferSorting due=null;
        for(var e:QUEUE.entrySet()) if (tick-e.getValue()>=0) { due=e.getKey();break; }
        if (due==null) return;
        QUEUE.remove(due);
        if (!due.pending || !due.options.auto || !(due.buffer.getLevel() instanceof ServerLevel level)
                || level.getServer()!=server || ReviewAccess.machine(level,due.buffer.getPos())!=due.buffer) return;
        try {
            var state=due.guard(false);
            if (state==Result.RECOVER) return;
            if (state!=Result.PREVIEW) { due.enqueue(40);return; }
            if (due.options.mode!=Mode.PRODUCT && !ReviewScanner.index(server).ready()) { due.enqueue(20);return; }
            var preview=new SortPlan(due,due.options);
            var result=SortTransaction.apply(due,preview);
            if (result==Result.COMPLETE) due.configure(due.options,true);
            else if (result!=Result.FAILED && result!=Result.RECOVER) due.enqueue(40);
        } catch (RuntimeException error) {
            GTLEnhancedcore.LOGGER.warn("Paused automatic pattern sort at {}",due.buffer.getPos(),error);
        }
    }
}
