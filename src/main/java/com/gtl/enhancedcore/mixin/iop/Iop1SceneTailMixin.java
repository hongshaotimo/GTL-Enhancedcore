package com.gtl.enhancedcore.mixin.iop;
import com.gtl.enhancedcore.client.renderer.Iop1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Iop1SceneTailMixin implements Iop1ScenePass {
    @Unique private Runnable iop1$attachment;
    @Unique private boolean iop1$drew;
    @Override public Runnable iop1$install(Runnable next){
        iop1$attachment=next;return next==null?null:this::iop1$drawOnce;
    }
    @Unique private void iop1$drawOnce(){
        var draw=iop1$attachment;
        if(draw!=null&&!iop1$drew){iop1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void iop1$begin(CallbackInfo ci){iop1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void iop1$finalPass(CallbackInfo ci){iop1$drawOnce();}
}
