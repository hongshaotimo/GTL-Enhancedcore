package com.gtl.enhancedcore.mixin.dh;
import com.gtl.enhancedcore.client.renderer.Dh2ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Dh2SceneTailMixin implements Dh2ScenePass {
    @Unique private Runnable dh2$attachment;
    @Unique private boolean dh2$drew;
    @Override public Runnable dh2$install(Runnable next){
        dh2$attachment=next;return next==null?null:this::dh2$drawOnce;
    }
    @Unique private void dh2$drawOnce(){
        var draw=dh2$attachment;
        if(draw!=null&&!dh2$drew){dh2$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void dh2$begin(CallbackInfo ci){dh2$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void dh2$finalPass(CallbackInfo ci){dh2$drawOnce();}
}
