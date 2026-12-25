package com.gtl.enhancedcore.mixin.hlc;
import com.gtl.enhancedcore.client.renderer.Hlc1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Hlc1SceneTailMixin implements Hlc1ScenePass {
    @Unique private Runnable hlc1$attachment;
    @Unique private boolean hlc1$drew;
    @Override public Runnable hlc1$install(Runnable next){
        hlc1$attachment=next;return next==null?null:this::hlc1$drawOnce;
    }
    @Unique private void hlc1$drawOnce(){
        var draw=hlc1$attachment;
        if(draw!=null&&!hlc1$drew){hlc1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void hlc1$begin(CallbackInfo ci){hlc1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void hlc1$finalPass(CallbackInfo ci){hlc1$drawOnce();}
}
