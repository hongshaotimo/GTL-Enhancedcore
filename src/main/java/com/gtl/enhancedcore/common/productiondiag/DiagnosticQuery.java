package com.gtl.enhancedcore.common.productiondiag;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server-thread call scope only. The caller has revalidated the viewer, host, network and
 * selected branch. Never persist, cache, serialize, or use a missing identity as a wildcard.
 * Absent references are null, absent numeric IDs are 0. Times are Unix milliseconds.
 */
public record DiagnosticQuery(ServerPlayer viewer, Source source, long session, long revision,
                              IGrid grid, long generation, UUID order, UUID plan, UUID dispatch,
                              MetaMachine machine, UUID task, long batch, AEKey key,
                              long fromMillis, long toMillis) {
    public enum Source { ORDER, MATERIAL, MACHINE, METER, PARALLEL, FAULT }
}
