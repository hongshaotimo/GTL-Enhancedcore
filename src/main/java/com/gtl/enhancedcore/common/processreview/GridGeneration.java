package com.gtl.enhancedcore.common.processreview;

import appeng.api.networking.IGrid;

public interface GridGeneration {
    long enhancedcore$topology();
    long enhancedcore$patterns();
    void enhancedcore$patternsChanged();

    static GridGeneration of(IGrid grid) { return (GridGeneration) grid.getCraftingService(); }
    static void changed(IGrid grid) {
        if (grid != null && grid.getCraftingService() instanceof GridGeneration generation)
            generation.enhancedcore$patternsChanged();
    }
}
