package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one ASC dummy world only; never a client-world or post-process draw. */
public interface Asc1ScenePass {
    Runnable asc1$install(Runnable geometry);
}
