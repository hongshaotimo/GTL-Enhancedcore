package com.gtl.enhancedcore.mixin.fef;
import com.gtl.enhancedcore.client.renderer.Fef1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Fef1SceneTailMixin implements Fef1ScenePass {
    @Unique private Runnable fef1$attachment;
    @Unique private boolean fef1$drew;
    @Override public Runnable fef1$install(Runnable next){
        fef1$attachment=next;return next==null?null:this::fef1$drawOnce;
    }
    @Unique private void fef1$drawOnce(){
        var draw=fef1$attachment;
        if(draw!=null&&!fef1$drew){fef1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void fef1$begin(CallbackInfo ci){fef1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void fef1$finalPass(CallbackInfo ci){fef1$drawOnce();}
}
