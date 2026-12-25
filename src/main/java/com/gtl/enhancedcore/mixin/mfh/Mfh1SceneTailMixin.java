package com.gtl.enhancedcore.mixin.mfh;
import com.gtl.enhancedcore.client.renderer.Mfh1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Mfh1SceneTailMixin implements Mfh1ScenePass {
    @Unique private Runnable mfh1$attachment;
    @Unique private boolean mfh1$drew;
    @Override public Runnable mfh1$install(Runnable next){
        mfh1$attachment=next;return next==null?null:this::mfh1$drawOnce;
    }
    @Unique private void mfh1$drawOnce(){
        var draw=mfh1$attachment;
        if(draw!=null&&!mfh1$drew){mfh1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void mfh1$begin(CallbackInfo ci){mfh1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void mfh1$finalPass(CallbackInfo ci){mfh1$drawOnce();}
}
