// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.machine;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public interface CompressedFusionSeriesVisual {
    int fusionVisualTier();

    long fusionVisualPulse();

    static void track(CompressedFusionSeriesVisual visual) {
        synchronized (CompressedFusionSeriesVisual.Index.LIVE) {
            CompressedFusionSeriesVisual.Index.LIVE.add(visual);
        }
    }

    static void untrack(CompressedFusionSeriesVisual visual) {
        synchronized (CompressedFusionSeriesVisual.Index.LIVE) {
            CompressedFusionSeriesVisual.Index.LIVE.remove(visual);
        }
    }

    static CompressedFusionSeriesVisual[] snapshot() {
        synchronized (CompressedFusionSeriesVisual.Index.LIVE) {
            return CompressedFusionSeriesVisual.Index.LIVE.toArray(CompressedFusionSeriesVisual[]::new);
        }
    }

    public static final class Index {
        private static final Set<CompressedFusionSeriesVisual> LIVE = Collections.newSetFromMap(new WeakHashMap<>());

        private Index() {
        }
    }
}
