package com.gtl.enhancedcore.mixin.led;
import com.gtl.enhancedcore.client.renderer.Led1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Led1SceneTailMixin implements Led1ScenePass {
    @Unique private Runnable led1$attachment;
    @Unique private boolean led1$drew;
    @Override public Runnable led1$install(Runnable next){
        led1$attachment=next;return next==null?null:this::led1$drawOnce;
    }
    public boolean led1$has(){return led1$attachment!=null;}
    public void led1$beforeGlass(){led1$drawOnce();}
    @Unique private void led1$drawOnce(){
        var draw=led1$attachment;
        if(draw!=null&&!led1$drew){led1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void led1$begin(CallbackInfo ci){led1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void led1$finalPass(CallbackInfo ci){led1$drawOnce();}
}
