package com.gtl.enhancedcore.mixin.aal;
import com.gtl.enhancedcore.client.renderer.Aal1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Aal1SceneTailMixin implements Aal1ScenePass {
    @Unique private Runnable aal1$attachment;
    @Unique private boolean aal1$drew;
    @Override public Runnable aal1$install(Runnable next){
        aal1$attachment=next;return next==null?null:this::aal1$drawOnce;
    }
    @Unique private void aal1$drawOnce(){
        var draw=aal1$attachment;
        if(draw!=null&&!aal1$drew){aal1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void aal1$begin(CallbackInfo ci){aal1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void aal1$finalPass(CallbackInfo ci){aal1$drawOnce();}
}
