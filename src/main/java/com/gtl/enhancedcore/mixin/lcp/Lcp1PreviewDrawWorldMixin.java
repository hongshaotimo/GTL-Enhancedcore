package com.gtl.enhancedcore.mixin.lcp;
import com.gtl.enhancedcore.client.preview.Lcp1PreviewRoute;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Last-resort route for native fallback or the cached renderer without a translucent pass. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Lcp1PreviewDrawWorldMixin {
    @Inject(method="drawWorld",at=@At("HEAD"),require=1)
    private void lcp$begin(CallbackInfo ci){Lcp1PreviewRoute.begin((WorldSceneRenderer)(Object)this);}
    @Inject(method="drawWorld",at=@At("TAIL"),require=1)
    private void lcp$finish(CallbackInfo ci){Lcp1PreviewRoute.finish((WorldSceneRenderer)(Object)this);}
}
