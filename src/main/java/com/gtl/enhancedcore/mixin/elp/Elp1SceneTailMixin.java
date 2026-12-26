package com.gtl.enhancedcore.mixin.elp;
import com.gtl.enhancedcore.client.renderer.Elp1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Elp1SceneTailMixin implements Elp1ScenePass {
    @Unique private Runnable elp1$attachment;
    @Unique private boolean elp1$drew;
    @Override public Runnable elp1$install(Runnable next){
        elp1$attachment=next;return next==null?null:this::elp1$drawOnce;
    }
    @Unique private void elp1$drawOnce(){
        var draw=elp1$attachment;
        if(draw!=null&&!elp1$drew){elp1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void elp1$begin(CallbackInfo ci){elp1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void elp1$finalPass(CallbackInfo ci){elp1$drawOnce();}
}
