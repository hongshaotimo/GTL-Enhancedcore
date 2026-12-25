package com.gtl.enhancedcore.mixin.ct;
import com.gtl.enhancedcore.client.renderer.Ct1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Ct1SceneTailMixin implements Ct1ScenePass {
    @Unique private Runnable ct1$attachment;
    @Unique private boolean ct1$drew;
    @Override public Runnable ct1$install(Runnable next){
        ct1$attachment=next;return next==null?null:this::ct1$drawOnce;
    }
    @Unique private void ct1$drawOnce(){
        var draw=ct1$attachment;
        if(draw!=null&&!ct1$drew){ct1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void ct1$begin(CallbackInfo ci){ct1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void ct1$finalPass(CallbackInfo ci){ct1$drawOnce();}
}
