package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one CT dummy world only; never a client-world or post-process draw. */
public interface Sbs1ScenePass {
    Runnable sbs1$install(Runnable geometry);
}
