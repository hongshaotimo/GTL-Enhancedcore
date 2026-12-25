package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one CT dummy world only; never a client-world or post-process draw. */
public interface Hs3ScenePass {
    Runnable hs3$install(Runnable geometry);
}
