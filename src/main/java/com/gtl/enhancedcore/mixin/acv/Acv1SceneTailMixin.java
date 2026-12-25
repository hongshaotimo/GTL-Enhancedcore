package com.gtl.enhancedcore.mixin.acv;
import com.gtl.enhancedcore.client.renderer.Acv1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Acv1SceneTailMixin implements Acv1ScenePass {
    @Unique private Runnable acv1$attachment;
    @Unique private boolean acv1$drew;
    @Override public Runnable acv1$install(Runnable next){
        acv1$attachment=next;return next==null?null:this::acv1$drawOnce;
    }
    @Unique private void acv1$drawOnce(){
        var draw=acv1$attachment;
        if(draw!=null&&!acv1$drew){acv1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void acv1$begin(CallbackInfo ci){acv1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void acv1$finalPass(CallbackInfo ci){acv1$drawOnce();}
}
