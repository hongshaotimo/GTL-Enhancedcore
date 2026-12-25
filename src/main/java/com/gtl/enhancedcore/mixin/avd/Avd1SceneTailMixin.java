package com.gtl.enhancedcore.mixin.avd;
import com.gtl.enhancedcore.client.renderer.Avd1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Avd1SceneTailMixin implements Avd1ScenePass {
    @Unique private Runnable avd1$attachment;
    @Unique private boolean avd1$drew;
    @Override public Runnable avd1$install(Runnable next){
        avd1$attachment=next;return next==null?null:this::avd1$drawOnce;
    }
    @Unique private void avd1$drawOnce(){
        var draw=avd1$attachment;
        if(draw!=null&&!avd1$drew){avd1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void avd1$begin(CallbackInfo ci){avd1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void avd1$finalPass(CallbackInfo ci){avd1$drawOnce();}
}
