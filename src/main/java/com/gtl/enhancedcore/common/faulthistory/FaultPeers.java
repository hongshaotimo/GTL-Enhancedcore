package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultLedger.*;

import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.parallelcheck.ParallelCheckAccess;
import com.gtl.enhancedcore.common.recipe.iv.*;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Synchronous scalar reads. Never call a sibling's paginated view from a hot callback. */
final class FaultPeers {
    private FaultPeers() {}
    static Link link(MetaMachine machine, IvJob job, MEPatternBufferPartMachine source) {
        if (job == null || job.trace == null || !(machine instanceof WorkableMultiblockMachine m)) return null;
        var receipt = MaterialOrders.receipt(job);
        if (receipt == null) return null;
        if (source == null) return null;
        var state = IvBuffers.state(source);
        if (state == null || !receipt.buffer().equals(state.identity) || !state.owner.equals(IvBuffers.ownerKey(m))) return null;
        var data = machine.getHolder().getSelf().getPersistentData();
        if (!data.hasUUID("EnhancedOrderController") || !receipt.machine().equals(data.getUUID("EnhancedOrderController"))) return null;
        long generation = MaterialTraceAccess.generation(source.getGrid());
        return new Link(receipt.order(), receipt.plan(), receipt.dispatch(), receipt.buffer(), receipt.machine(), generation);
    }

    static ParallelCheckAccess.Snapshot snapshot(MetaMachine machine, IvJob job) {
        return ParallelCheckAccess.snapshotForJob(machine, job);
    }

    static void observe(Object machine, String state) { ParallelCheckAccess.observe(machine, state); }
}
