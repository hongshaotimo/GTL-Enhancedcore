package com.gtl.enhancedcore.mixin.sal;
import com.gtl.enhancedcore.client.renderer.Sal4ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Sal4SceneTailMixin implements Sal4ScenePass {
    @Unique private Runnable sal4$attachment;
    @Unique private boolean sal4$drew;
    @Override public Runnable sal4$install(Runnable next){
        sal4$attachment=next;return next==null?null:this::sal4$drawOnce;
    }
    @Unique private void sal4$drawOnce(){
        var draw=sal4$attachment;
        if(draw!=null&&!sal4$drew){sal4$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void sal4$begin(CallbackInfo ci){sal4$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void sal4$finalPass(CallbackInfo ci){sal4$drawOnce();}
}
