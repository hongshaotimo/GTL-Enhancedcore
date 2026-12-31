package com.gtl.enhancedcore.common.recipe.iv;

import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.StorageHelper;
import appeng.api.stacks.AEKey;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;

/** Abort all selected work immediately; drain recoverable stock even without a formed controller. */
public final class IvCancellation {
    private record Return(IvJob job, Map<AEKey, Long> stock, AEKey key) {}
    private IvCancellation() {}

    private static void collect(ArrayList<Return> selected, Iterable<IvJob> jobs, int skip, int limit) {
        for (var job : jobs) {
            skip = collectStock(selected, job, job.refunds, skip, limit);
            if (selected.size() == limit) break;
            skip = collectStock(selected, job, job.pending, skip, limit);
            if (selected.size() == limit) break;
        }
    }

    private static int collectStock(ArrayList<Return> selected, IvJob job, Map<AEKey, Long> stock,
                                    int skip, int limit) {
        if (skip >= stock.size()) return skip - stock.size();
        for (var key : stock.keySet()) {
            if (skip > 0) {
                skip--;
                continue;
            }
            selected.add(new Return(job, stock, key));
            if (selected.size() == limit) break;
        }
        return 0;
    }

    public static void cancel(MEPatternBufferPartMachineBase buffer,int slot) {
        if(buffer.isRemote() || !IvBuffers.isolated(buffer))return;
        var state=IvBuffers.state(buffer);
        if(!state.healthy()){state.message="gtl_enhancedcore.gui.iv_cancel_corrupt";return;}
        state.accepting=false;
        for(var job:state.jobs)if(slot<0 || job.slot==slot){
            long aborted=job.parallel;
            job.cancel();
            state.trackCancelled(job);
            IvTaskLog.event(buffer,job,"CANCEL","ALL_UNFINISHED_WORK_CANCELLED","cancelledOperations",job.cancelledOperations,
                    "abortedRunningOperations",aborted,"refunds",IvTaskLog.stock(job.refunds),"completedOutput",IvTaskLog.stock(job.pending));
        }
        state.message="gtl_enhancedcore.gui.iv_cancel_message";
        buffer.markDirty(); ICraftingProvider.requestUpdate(buffer.getMainNode());
        returnStock(buffer);
    }
    public static void resume(MEPatternBufferPartMachineBase buffer){
        setAccepting(buffer,true);
    }
    public static void setAccepting(MEPatternBufferPartMachineBase buffer,boolean accepting){
        if(buffer.isRemote() || !IvBuffers.isolated(buffer))return;
        var state=IvBuffers.state(buffer); if(!state.healthy())return;
        state.accepting=accepting;state.message="";buffer.markDirty();ICraftingProvider.requestUpdate(buffer.getMainNode());
        IvTaskLog.event(buffer,null,"ADMISSION",accepting?"RESUMED":"PAUSED");
    }
    public static void returnStock(MEPatternBufferPartMachineBase buffer){
        var state=IvBuffers.state(buffer);
        if(buffer.isRemote() || state==null || !state.dedicated() || !state.healthy())return;
        if (state.cancelledJobs.isEmpty()) return;
        int total = 0;
        for (var job : state.cancelledJobs)
            total += job.refunds.size() + job.pending.size();
        int attempts = Math.min(64, total);
        int start = total == 0 ? 0 : Math.floorMod(state.returnCursor, total);
        var grid = total == 0 ? null : buffer.getGrid();
        boolean online = grid != null && buffer.getMainNode().isActive();
        // Snapshot only the selected keys before inserting. The maps shrink during transfer.
        var returns = new ArrayList<Return>(online ? attempts : 0);
        if (online) {
            collect(returns, state.cancelledJobs, start, attempts);
            if (returns.size() < attempts) collect(returns, state.cancelledJobs, 0, attempts);
        }
        var refundHost = total == 0 ? null :
                com.gtl.enhancedcore.common.faulthistory.FaultSignals.refundController(buffer);
        for (var item : returns) {
            if(!com.gtl.enhancedcore.common.production.StockControl.sameNetwork(buffer,item.job)){
                com.gtl.enhancedcore.common.faulthistory.FaultSignals.refundRoute(refundHost,buffer,item.job,true,true);
                continue;
            }
            long offered=item.stock.get(item.key);
            long inserted=StorageHelper.poweredInsert(grid.getEnergyService(),grid.getStorageService().getInventory(),item.key,offered,IActionSource.ofMachine(buffer));
            if(inserted<0 || inserted>offered)throw new IllegalStateException("Invalid ME refund amount");
            com.gtl.enhancedcore.common.faulthistory.FaultSignals.refund(
                    refundHost,buffer,item.job,item.key,offered,inserted,item.stock==item.job.refunds);
            if(inserted==0)continue;
            if(item.stock==item.job.pending) {
                long product=item.job.deliveredProduct(item.key,inserted);
                if(product>0&&com.gtl.enhancedcore.common.production.ProductionMeter.watching())
                    com.gtl.enhancedcore.common.production.ProductionMeter.delivered(IvBuffers.controller(buffer),item.job.id,item.key,product);
            } else com.gtl.enhancedcore.common.materialtrace.MaterialEvents.delivered(item.job, item.key, 0, 0, inserted);
            if(inserted==offered)item.stock.remove(item.key);else item.stock.put(item.key,offered-inserted);
            buffer.markDirty();IvTaskLog.event(buffer,item.job,item.stock==item.job.refunds?"REFUND":"OUTPUT","OK",
                    "key",item.key.toTagGeneric().toString(),"offered",offered,"inserted",inserted,"left",offered-inserted);
        }
        state.returnCursor = total == 0 ? 0 : (start + attempts) % total;
        Set<IvJob> drained = null;
        for(var job : state.cancelledJobs) {
            if (!online && (!job.pending.isEmpty() || !job.refunds.isEmpty()))
                com.gtl.enhancedcore.common.faulthistory.FaultSignals.refundRoute(refundHost,buffer,job,grid!=null,false);
            // Completed output must also drain after controller removal or while it is switched off.
            if(job.pending.isEmpty() && job.pendingOperations>0){
                job.deliveredOperations=Math.addExact(job.deliveredOperations,job.pendingOperations);
                job.pendingOperations=0;job.validateAccounting();buffer.markDirty();
            }
            if(job.cancelled && job.done()){
                IvTaskLog.event(buffer,job,"RETIRE","CANCELLED_AND_DRAINED","cancelledOperations",job.cancelledOperations,"deliveredOperations",job.deliveredOperations);
                if (drained == null) drained = Collections.newSetFromMap(new IdentityHashMap<>());
                drained.add(job);
            }
        }
        if (drained != null) {
            state.retireCancelled(drained);
            buffer.markDirty();
        }
    }
}
