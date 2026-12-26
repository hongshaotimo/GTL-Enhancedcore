package com.gtl.enhancedcore.client.renderer;
/** Scoped hook for one MEX dummy world only; never a client-world or post-process draw. */
public interface Mex3ScenePass {
    Runnable mex3$install(Runnable geometry);
}
