package com.gtl.enhancedcore.mixin.pcp;
import com.gtl.enhancedcore.client.renderer.Pcp1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Pcp1SceneTailMixin implements Pcp1ScenePass {
    @Unique private Runnable pcp1$attachment;
    @Unique private boolean pcp1$drew;
    @Override public Runnable pcp1$install(Runnable next){
        pcp1$attachment=next;return next==null?null:this::pcp1$drawOnce;
    }
    @Unique private void pcp1$drawOnce(){
        var draw=pcp1$attachment;
        if(draw!=null&&!pcp1$drew){pcp1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void pcp1$begin(CallbackInfo ci){pcp1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void pcp1$finalPass(CallbackInfo ci){pcp1$drawOnce();}
}
