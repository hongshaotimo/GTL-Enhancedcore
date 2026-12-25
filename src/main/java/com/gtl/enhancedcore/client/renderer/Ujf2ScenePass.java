package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one CT dummy world only; never a client-world or post-process draw. */
public interface Ujf2ScenePass {
    Runnable ujf2$install(Runnable geometry);
    boolean ujf2$has();
    void ujf2$beforeGlass();
}
