package com.gtl.enhancedcore.mixin.syf;
import com.gtl.enhancedcore.client.renderer.Syf1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Syf1SceneTailMixin implements Syf1ScenePass {
    @Unique private Runnable syf1$attachment;
    @Unique private boolean syf1$drew;
    @Override public Runnable syf1$install(Runnable next){
        syf1$attachment=next;return next==null?null:this::syf1$drawOnce;
    }
    @Unique private void syf1$drawOnce(){
        var draw=syf1$attachment;
        if(draw!=null&&!syf1$drew){syf1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void syf1$begin(CallbackInfo ci){syf1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void syf1$finalPass(CallbackInfo ci){syf1$drawOnce();}
}
