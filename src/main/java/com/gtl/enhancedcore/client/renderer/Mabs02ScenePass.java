package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one CT dummy world only; never a client-world or post-process draw. */
public interface Mabs02ScenePass {
    Runnable mabs02$install(Runnable geometry);
}
