package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one CT dummy world only; never a client-world or post-process draw. */
public interface Bsl1ScenePass {
    Runnable bsl1$install(Runnable geometry);
}
