package com.gtl.enhancedcore.mixin.hfbr;
import com.gtl.enhancedcore.client.renderer.Hfbr1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Hfbr1SceneTailMixin implements Hfbr1ScenePass {
    @Unique private Runnable hfbr1$attachment;
    @Unique private boolean hfbr1$drew;
    @Override public Runnable hfbr1$install(Runnable next){
        hfbr1$attachment=next;return next==null?null:this::hfbr1$drawOnce;
    }
    @Unique private void hfbr1$drawOnce(){
        var draw=hfbr1$attachment;
        if(draw!=null&&!hfbr1$drew){hfbr1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void hfbr1$begin(CallbackInfo ci){hfbr1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void hfbr1$finalPass(CallbackInfo ci){hfbr1$drawOnce();}
}
