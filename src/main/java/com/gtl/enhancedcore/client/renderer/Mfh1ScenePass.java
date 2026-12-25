package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one MFH dummy world only; never a client-world or post-process draw. */
public interface Mfh1ScenePass {
    Runnable mfh1$install(Runnable geometry);
}
