package com.gtl.enhancedcore.mixin.wfc;
import com.gtl.enhancedcore.client.preview.Wfc2PreviewRoute;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Last-resort route for native fallback or the cached renderer without a translucent pass. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Wfc2PreviewDrawWorldMixin {
    @Inject(method="drawWorld",at=@At("HEAD"),require=1)
    private void wfc2$begin(CallbackInfo ci){Wfc2PreviewRoute.begin((WorldSceneRenderer)(Object)this);}
    @Inject(method="drawWorld",at=@At("TAIL"),require=1)
    private void wfc2$finish(CallbackInfo ci){Wfc2PreviewRoute.finish((WorldSceneRenderer)(Object)this);}
}
