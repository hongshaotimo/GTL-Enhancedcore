package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one ASC dummy world only; never a client-world or post-process draw. */
public interface Are1ScenePass {
    Runnable are1$install(Runnable geometry);
}
