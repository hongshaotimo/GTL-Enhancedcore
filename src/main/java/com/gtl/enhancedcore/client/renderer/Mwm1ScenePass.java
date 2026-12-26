package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one MWM dummy world only; never a client-world or post-process draw. */
public interface Mwm1ScenePass {
    Runnable mwm1$install(Runnable geometry);
}
