package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one MCN dummy world only; never a client-world or post-process draw. */
public interface Mcn1ScenePass {
    Runnable mcn1$install(Runnable geometry);
}
