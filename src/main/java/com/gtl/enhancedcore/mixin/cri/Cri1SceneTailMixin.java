package com.gtl.enhancedcore.mixin.cri;
import com.gtl.enhancedcore.client.renderer.Cri1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Cri1SceneTailMixin implements Cri1ScenePass {
    @Unique private Runnable cri1$attachment;
    @Unique private boolean cri1$drew;
    @Override public Runnable cri1$install(Runnable next){
        cri1$attachment=next;return next==null?null:this::cri1$drawOnce;
    }
    @Unique private void cri1$drawOnce(){
        var draw=cri1$attachment;
        if(draw!=null&&!cri1$drew){cri1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void cri1$begin(CallbackInfo ci){cri1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void cri1$finalPass(CallbackInfo ci){cri1$drawOnce();}
}
