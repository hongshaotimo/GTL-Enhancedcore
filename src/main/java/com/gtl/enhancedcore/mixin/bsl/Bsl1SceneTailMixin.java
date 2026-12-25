package com.gtl.enhancedcore.mixin.bsl;
import com.gtl.enhancedcore.client.renderer.Bsl1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Bsl1SceneTailMixin implements Bsl1ScenePass {
    @Unique private Runnable bsl1$attachment;
    @Unique private boolean bsl1$drew;
    @Override public Runnable bsl1$install(Runnable next){
        bsl1$attachment=next;return next==null?null:this::bsl1$drawOnce;
    }
    @Unique private void bsl1$drawOnce(){
        var draw=bsl1$attachment;
        if(draw!=null&&!bsl1$drew){bsl1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void bsl1$begin(CallbackInfo ci){bsl1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void bsl1$finalPass(CallbackInfo ci){bsl1$drawOnce();}
}
