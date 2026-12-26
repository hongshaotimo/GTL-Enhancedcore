package com.gtl.enhancedcore.mixin.aio;
import com.gtl.enhancedcore.client.renderer.Aio1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Aio1SceneTailMixin implements Aio1ScenePass {
    @Unique private Runnable aio1$attachment;
    @Unique private boolean aio1$drew;
    @Override public Runnable aio1$install(Runnable next){
        aio1$attachment=next;return next==null?null:this::aio1$drawOnce;
    }
    @Unique private void aio1$drawOnce(){
        var draw=aio1$attachment;
        if(draw!=null&&!aio1$drew){aio1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void aio1$begin(CallbackInfo ci){aio1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void aio1$finalPass(CallbackInfo ci){aio1$drawOnce();}
}
