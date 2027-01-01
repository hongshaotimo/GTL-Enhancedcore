// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.machine;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public interface FusionSeriesVisual {
    int fusionVisualTier();

    long fusionVisualPulse();

    static void track(FusionSeriesVisual visual) {
        synchronized (FusionSeriesVisual.Index.LIVE) {
            FusionSeriesVisual.Index.LIVE.add(visual);
        }
    }

    static void untrack(FusionSeriesVisual visual) {
        synchronized (FusionSeriesVisual.Index.LIVE) {
            FusionSeriesVisual.Index.LIVE.remove(visual);
        }
    }

    static FusionSeriesVisual[] snapshot() {
        synchronized (FusionSeriesVisual.Index.LIVE) {
            return FusionSeriesVisual.Index.LIVE.toArray(FusionSeriesVisual[]::new);
        }
    }

    public static final class Index {
        private static final Set<FusionSeriesVisual> LIVE = Collections.newSetFromMap(new WeakHashMap<>());

        private Index() {
        }
    }
}
