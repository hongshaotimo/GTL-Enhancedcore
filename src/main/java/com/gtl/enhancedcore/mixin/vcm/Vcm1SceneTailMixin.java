package com.gtl.enhancedcore.mixin.vcm;
import com.gtl.enhancedcore.client.renderer.Vcm1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Vcm1SceneTailMixin implements Vcm1ScenePass {
    @Unique private Runnable vcm1$attachment;
    @Unique private boolean vcm1$drew;
    @Override public Runnable vcm1$install(Runnable next){
        vcm1$attachment=next;return next==null?null:this::vcm1$drawOnce;
    }
    @Unique private void vcm1$drawOnce(){
        var draw=vcm1$attachment;
        if(draw!=null&&!vcm1$drew){vcm1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void vcm1$begin(CallbackInfo ci){vcm1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void vcm1$finalPass(CallbackInfo ci){vcm1$drawOnce();}
}
