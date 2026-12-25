package com.gtl.enhancedcore.mixin.mlf;
import com.gtl.enhancedcore.client.preview.Mlf1PreviewRoute;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Last-resort route for native fallback or the cached renderer without a translucent pass. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Mlf1PreviewDrawWorldMixin {
    @Inject(method="drawWorld",at=@At("HEAD"),require=1)
    private void mlf$begin(CallbackInfo ci){Mlf1PreviewRoute.begin((WorldSceneRenderer)(Object)this);}
    @Inject(method="drawWorld",at=@At("TAIL"),require=1)
    private void mlf$finish(CallbackInfo ci){Mlf1PreviewRoute.finish((WorldSceneRenderer)(Object)this);}
}
