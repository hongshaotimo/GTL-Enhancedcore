package com.gtl.enhancedcore.mixin.mpr;
import com.gtl.enhancedcore.client.renderer.Mpr1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Mpr1SceneTailMixin implements Mpr1ScenePass {
    @Unique private Runnable mpr1$attachment;
    @Unique private boolean mpr1$drew;
    @Override public Runnable mpr1$install(Runnable next){
        mpr1$attachment=next;return next==null?null:this::mpr1$drawOnce;
    }
    @Unique private void mpr1$drawOnce(){
        var draw=mpr1$attachment;
        if(draw!=null&&!mpr1$drew){mpr1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void mpr1$begin(CallbackInfo ci){mpr1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void mpr1$finalPass(CallbackInfo ci){mpr1$drawOnce();}
}
