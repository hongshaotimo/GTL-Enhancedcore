package com.gtl.enhancedcore.mixin.dfe;
import com.gtl.enhancedcore.client.renderer.Dfe1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Dfe1SceneTailMixin implements Dfe1ScenePass {
    @Unique private Runnable dfe1$attachment;
    @Unique private boolean dfe1$drew;
    @Override public Runnable dfe1$install(Runnable next){
        dfe1$attachment=next;return next==null?null:this::dfe1$drawOnce;
    }
    @Unique private void dfe1$drawOnce(){
        var draw=dfe1$attachment;
        if(draw!=null&&!dfe1$drew){dfe1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void dfe1$begin(CallbackInfo ci){dfe1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void dfe1$finalPass(CallbackInfo ci){dfe1$drawOnce();}
}
