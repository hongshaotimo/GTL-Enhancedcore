package com.gtl.enhancedcore.common.machine;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Common-only render contract. Server class loading must never reference client objects.
 * Implementations call track/untrack on the physical client from onLoad/onUnload.
 */
public interface CompressedFusionSeriesVisual extends FittingMotion.Reactor {
    /** Actual formed stage 1..5, never the immediately payable or merely unlocked stage. */
    int fusionVisualTier();

    /** Latest accepted job tick, or MIN_VALUE when stopped, unformed or explicitly reset. */
    long fusionVisualPulse();

    static void track(CompressedFusionSeriesVisual visual) {
        synchronized (Index.LIVE) { Index.LIVE.add(visual); }
    }

    static void untrack(CompressedFusionSeriesVisual visual) {
        synchronized (Index.LIVE) { Index.LIVE.remove(visual); }
    }

    static CompressedFusionSeriesVisual[] snapshot() {
        synchronized (Index.LIVE) { return Index.LIVE.toArray(CompressedFusionSeriesVisual[]::new); }
    }

    final class Index {
        private Index() {}
        private static final Set<CompressedFusionSeriesVisual> LIVE = Collections.newSetFromMap(new WeakHashMap<>());
    }
}

