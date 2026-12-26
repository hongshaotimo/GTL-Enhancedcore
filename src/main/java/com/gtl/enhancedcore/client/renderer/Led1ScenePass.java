package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one CT dummy world only; never a client-world or post-process draw. */
public interface Led1ScenePass {
    Runnable led1$install(Runnable geometry);
    boolean led1$has();
    void led1$beforeGlass();
}
