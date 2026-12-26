package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one MPR dummy world only; never a client-world or post-process draw. */
public interface Mpr1ScenePass {
    Runnable mpr1$install(Runnable geometry);
}
