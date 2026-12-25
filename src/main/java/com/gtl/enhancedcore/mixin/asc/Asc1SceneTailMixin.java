package com.gtl.enhancedcore.mixin.asc;
import com.gtl.enhancedcore.client.renderer.Asc1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Asc1SceneTailMixin implements Asc1ScenePass {
    @Unique private Runnable asc1$attachment;
    @Unique private boolean asc1$drew;
    @Override public Runnable asc1$install(Runnable next){
        asc1$attachment=next;return next==null?null:this::asc1$drawOnce;
    }
    @Unique private void asc1$drawOnce(){
        var draw=asc1$attachment;
        if(draw!=null&&!asc1$drew){asc1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void asc1$begin(CallbackInfo ci){asc1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void asc1$finalPass(CallbackInfo ci){asc1$drawOnce();}
}
