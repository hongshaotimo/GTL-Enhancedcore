package com.gtl.enhancedcore.mixin.mcn;
import com.gtl.enhancedcore.client.renderer.Mcn1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Mcn1SceneTailMixin implements Mcn1ScenePass {
    @Unique private Runnable mcn1$attachment;
    @Unique private boolean mcn1$drew;
    @Override public Runnable mcn1$install(Runnable next){
        mcn1$attachment=next;return next==null?null:this::mcn1$drawOnce;
    }
    @Unique private void mcn1$drawOnce(){
        var draw=mcn1$attachment;
        if(draw!=null&&!mcn1$drew){mcn1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void mcn1$begin(CallbackInfo ci){mcn1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void mcn1$finalPass(CallbackInfo ci){mcn1$drawOnce();}
}
