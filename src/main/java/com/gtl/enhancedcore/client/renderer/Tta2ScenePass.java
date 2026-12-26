package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one ASC dummy world only; never a client-world or post-process draw. */
public interface Tta2ScenePass {
    Runnable tta2$install(Runnable geometry);
}
