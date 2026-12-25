package com.gtl.enhancedcore.mixin.lgc;
import com.gtl.enhancedcore.client.preview.Lgc1PreviewRoute;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Last-resort route for native fallback or the cached renderer without a translucent pass. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Lgc1PreviewDrawWorldMixin {
    @Inject(method="drawWorld",at=@At("HEAD"),require=1)
    private void lgc$begin(CallbackInfo ci){Lgc1PreviewRoute.begin((WorldSceneRenderer)(Object)this);}
    @Inject(method="drawWorld",at=@At("TAIL"),require=1)
    private void lgc$finish(CallbackInfo ci){Lgc1PreviewRoute.finish((WorldSceneRenderer)(Object)this);}
}
