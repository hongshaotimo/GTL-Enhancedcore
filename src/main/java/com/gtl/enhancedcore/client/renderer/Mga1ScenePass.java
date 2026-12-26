package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one CT dummy world only; never a client-world or post-process draw. */
public interface Mga1ScenePass {
    Runnable mga1$install(Runnable geometry);
    boolean mga1$has();
    void mga1$beforeGlass();
}
