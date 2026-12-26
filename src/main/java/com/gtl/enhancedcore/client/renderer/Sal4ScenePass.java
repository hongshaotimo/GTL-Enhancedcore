package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one ASC dummy world only; never a client-world or post-process draw. */
public interface Sal4ScenePass {
    Runnable sal4$install(Runnable geometry);
}
