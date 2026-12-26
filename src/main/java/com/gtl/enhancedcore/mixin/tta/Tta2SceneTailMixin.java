package com.gtl.enhancedcore.mixin.tta;
import com.gtl.enhancedcore.client.renderer.Tta2ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Tta2SceneTailMixin implements Tta2ScenePass {
    @Unique private Runnable tta2$attachment;
    @Unique private boolean tta2$drew;
    @Override public Runnable tta2$install(Runnable next){
        tta2$attachment=next;return next==null?null:this::tta2$drawOnce;
    }
    @Unique private void tta2$drawOnce(){
        var draw=tta2$attachment;
        if(draw!=null&&!tta2$drew){tta2$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void tta2$begin(CallbackInfo ci){tta2$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void tta2$finalPass(CallbackInfo ci){tta2$drawOnce();}
}
