package com.gtl.enhancedcore.mixin.eic2;
import com.gtl.enhancedcore.client.preview.Eic2PreviewRoute;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Last-resort route for native fallback or the cached renderer without a translucent pass. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Eic2PreviewDrawWorldMixin {
    @Inject(method="drawWorld",at=@At("HEAD"),require=1)
    private void eic2$begin(CallbackInfo ci){Eic2PreviewRoute.begin((WorldSceneRenderer)(Object)this);}
    @Inject(method="drawWorld",at=@At("TAIL"),require=1)
    private void eic2$finish(CallbackInfo ci){Eic2PreviewRoute.finish((WorldSceneRenderer)(Object)this);}
}
