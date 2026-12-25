package com.gtl.enhancedcore.mixin.mdi;
import com.gtl.enhancedcore.client.renderer.Mdi2ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Mdi2SceneTailMixin implements Mdi2ScenePass {
    @Unique private Runnable mdi2$attachment;
    @Unique private boolean mdi2$drew;
    @Override public Runnable mdi2$install(Runnable next){
        mdi2$attachment=next;return next==null?null:this::mdi2$drawOnce;
    }
    @Unique private void mdi2$drawOnce(){
        var draw=mdi2$attachment;
        if(draw!=null&&!mdi2$drew){mdi2$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void mdi2$begin(CallbackInfo ci){mdi2$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void mdi2$finalPass(CallbackInfo ci){mdi2$drawOnce();}
}
