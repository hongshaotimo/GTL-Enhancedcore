package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one CT dummy world only; never a client-world or post-process draw. */
public interface Iop1ScenePass {
    Runnable iop1$install(Runnable geometry);
}
