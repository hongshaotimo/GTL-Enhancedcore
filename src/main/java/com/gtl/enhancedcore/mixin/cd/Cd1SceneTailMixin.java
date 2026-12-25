package com.gtl.enhancedcore.mixin.cd;
import com.gtl.enhancedcore.client.renderer.Cd1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Cd1SceneTailMixin implements Cd1ScenePass {
    @Unique private Runnable cd1$attachment;
    @Unique private boolean cd1$drew;
    @Override public Runnable cd1$install(Runnable next){
        cd1$attachment=next;return next==null?null:this::cd1$drawOnce;
    }
    @Unique private void cd1$drawOnce(){
        var draw=cd1$attachment;
        if(draw!=null&&!cd1$drew){cd1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void cd1$begin(CallbackInfo ci){cd1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void cd1$finalPass(CallbackInfo ci){cd1$drawOnce();}
}
