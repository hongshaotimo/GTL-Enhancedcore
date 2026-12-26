package com.gtl.enhancedcore.mixin.mwm;
import com.gtl.enhancedcore.client.renderer.Mwm1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Mwm1SceneTailMixin implements Mwm1ScenePass {
    @Unique private Runnable mwm1$attachment;
    @Unique private boolean mwm1$drew;
    @Override public Runnable mwm1$install(Runnable next){
        mwm1$attachment=next;return next==null?null:this::mwm1$drawOnce;
    }
    @Unique private void mwm1$drawOnce(){
        var draw=mwm1$attachment;
        if(draw!=null&&!mwm1$drew){mwm1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void mwm1$begin(CallbackInfo ci){mwm1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void mwm1$finalPass(CallbackInfo ci){mwm1$drawOnce();}
}
