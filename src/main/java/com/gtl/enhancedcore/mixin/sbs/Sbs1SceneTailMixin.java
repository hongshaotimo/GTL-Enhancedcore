package com.gtl.enhancedcore.mixin.sbs;
import com.gtl.enhancedcore.client.renderer.Sbs1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Sbs1SceneTailMixin implements Sbs1ScenePass {
    @Unique private Runnable sbs1$attachment;
    @Unique private boolean sbs1$drew;
    @Override public Runnable sbs1$install(Runnable next){
        sbs1$attachment=next;return next==null?null:this::sbs1$drawOnce;
    }
    @Unique private void sbs1$drawOnce(){
        var draw=sbs1$attachment;
        if(draw!=null&&!sbs1$drew){sbs1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void sbs1$begin(CallbackInfo ci){sbs1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void sbs1$finalPass(CallbackInfo ci){sbs1$drawOnce();}
}
