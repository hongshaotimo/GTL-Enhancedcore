package com.gtl.enhancedcore.mixin.aec;
import com.gtl.enhancedcore.client.renderer.Aec1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Aec1SceneTailMixin implements Aec1ScenePass {
    @Unique private Runnable aec1$attachment;
    @Unique private boolean aec1$drew;
    @Override public Runnable aec1$install(Runnable next){
        aec1$attachment=next;return next==null?null:this::aec1$drawOnce;
    }
    @Unique private void aec1$drawOnce(){
        var draw=aec1$attachment;
        if(draw!=null&&!aec1$drew){aec1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void aec1$begin(CallbackInfo ci){aec1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void aec1$finalPass(CallbackInfo ci){aec1$drawOnce();}
}
