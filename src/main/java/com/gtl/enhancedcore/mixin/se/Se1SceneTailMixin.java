package com.gtl.enhancedcore.mixin.se;
import com.gtl.enhancedcore.client.renderer.Se1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Se1SceneTailMixin implements Se1ScenePass {
    @Unique private Runnable se1$attachment;
    @Unique private boolean se1$drew;
    @Override public Runnable se1$install(Runnable next){
        se1$attachment=next;return next==null?null:this::se1$drawOnce;
    }
    @Unique private void se1$drawOnce(){
        var draw=se1$attachment;
        if(draw!=null&&!se1$drew){se1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void se1$begin(CallbackInfo ci){se1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void se1$finalPass(CallbackInfo ci){se1$drawOnce();}
}
