package com.gtl.enhancedcore.mixin.hs;
import com.gtl.enhancedcore.client.renderer.Hs3ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Hs3SceneTailMixin implements Hs3ScenePass {
    @Unique private Runnable hs3$attachment;
    @Unique private boolean hs3$drew;
    @Override public Runnable hs3$install(Runnable next){
        hs3$attachment=next;return next==null?null:this::hs3$drawOnce;
    }
    @Unique private void hs3$drawOnce(){
        var draw=hs3$attachment;
        if(draw!=null&&!hs3$drew){hs3$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void hs3$begin(CallbackInfo ci){hs3$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void hs3$finalPass(CallbackInfo ci){hs3$drawOnce();}
}
