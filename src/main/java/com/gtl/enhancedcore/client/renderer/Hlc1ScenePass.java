package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one ASC dummy world only; never a client-world or post-process draw. */
public interface Hlc1ScenePass {
    Runnable hlc1$install(Runnable geometry);
}
