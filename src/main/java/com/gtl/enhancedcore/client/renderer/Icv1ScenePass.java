package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one ICV dummy world only; never a client-world or post-process draw. */
public interface Icv1ScenePass {
    Runnable icv1$install(Runnable geometry);
}
