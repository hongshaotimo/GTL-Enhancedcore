package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one CT dummy world only; never a client-world or post-process draw. */
public interface Dh2ScenePass {
    Runnable dh2$install(Runnable geometry);
}
