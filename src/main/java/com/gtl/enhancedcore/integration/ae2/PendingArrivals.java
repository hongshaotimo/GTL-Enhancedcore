package com.gtl.enhancedcore.integration.ae2;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;

/**
 * A long run of refused fluids can delay a new item for dozens of AE2 polling intervals.
 * Remember an arrival of each kind, never a quantity. After repeated denials the regular
 * cursor still has the first offer. A fresh arrival of the other kind may take the second.
 */
final class PendingArrivals {
    private AEKey item;
    private AEKey fluid;
    private boolean preferItem;
    private boolean preferFluid;
    private int recoveryOffers;

    void added(AEKey key) {
        if (key instanceof AEItemKey) item = key;
        else if (key instanceof AEFluidKey) fluid = key;
    }

    void stalled(AEKey refused, int size) {
        // Only a substantial queue which actually encountered the refusal limit is a replay.
        // Forget the hint after at most one successful pass, even with continuous new arrivals.
        if (size >= 32) recoveryOffers = size;
        preferItem = refused instanceof AEFluidKey;
        preferFluid = refused instanceof AEItemKey;
    }

    int allowance(IGrid grid, int limit) {
        return recoveryOffers > 0 && grid instanceof GridRecovery recovery
                ? recovery.enhancedcore$replayAllowance(limit) : limit;
    }

    void delivered(IGrid grid, int offers) {
        if (offers == 0 || recoveryOffers == 0) return;
        if (grid instanceof GridRecovery recovery) recovery.enhancedcore$recordReplay(offers);
        recoveryOffers = Math.max(0, recoveryOffers - offers);
    }

    AEKey take() {
        AEKey next = preferItem ? item : preferFluid ? fluid : null;
        // During a long replay, newly arriving goods should not wait for the whole
        // backlog again. Every hint is still consumed once and never owns the stock.
        if (recoveryOffers == 0) preferItem = preferFluid = false;
        if (next == item) item = null;
        if (next == fluid) fluid = null;
        return next;
    }

    void clear() {
        item = fluid = null;
        preferItem = preferFluid = false;
        recoveryOffers = 0;
    }
}
