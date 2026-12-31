package com.gtl.enhancedcore.client.performance;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Set;

public final class RendererRegistrations {
    public static final String REGISTRY =
            "Lcom/lowdragmc/lowdraglib/client/renderer/IRenderer;EVENT_REGISTERS:Ljava/util/Set;";

    private RendererRegistrations() {}

    /** IRenderer.registerEvent synchronizes on this set. Never hold its lock during renderer callbacks. */
    public static <T> Iterator<T> snapshot(Set<T> registered) {
        synchronized (registered) {
            return new ArrayList<>(registered).iterator();
        }
    }
}
