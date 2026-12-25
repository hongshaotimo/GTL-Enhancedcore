package com.gtl.enhancedcore.mixin.lic;
import com.gtl.enhancedcore.client.renderer.Lic1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Lic1SceneTailMixin implements Lic1ScenePass {
    @Unique private Runnable lic1$attachment;
    @Unique private boolean lic1$drew;
    @Override public Runnable lic1$install(Runnable next){
        lic1$attachment=next;return next==null?null:this::lic1$drawOnce;
    }
    @Unique private void lic1$drawOnce(){
        var draw=lic1$attachment;
        if(draw!=null&&!lic1$drew){lic1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void lic1$begin(CallbackInfo ci){lic1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void lic1$finalPass(CallbackInfo ci){lic1$drawOnce();}
}
