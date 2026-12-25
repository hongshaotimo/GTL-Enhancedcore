package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one CT dummy world only; never a client-world or post-process draw. */
public interface Coal1ScenePass {
    Runnable coal1$install(Runnable geometry);
    boolean coal1$has();
    void coal1$beforeGlass();
}
