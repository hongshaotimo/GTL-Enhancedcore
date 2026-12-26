package com.gtl.enhancedcore.mixin.pcb;
import com.gtl.enhancedcore.client.renderer.Pcb1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Pcb1SceneTailMixin implements Pcb1ScenePass {
    @Unique private Runnable pcb1$attachment;
    @Unique private boolean pcb1$drew;
    @Override public Runnable pcb1$install(Runnable next){
        pcb1$attachment=next;return next==null?null:this::pcb1$drawOnce;
    }
    @Unique private void pcb1$drawOnce(){
        var draw=pcb1$attachment;
        if(draw!=null&&!pcb1$drew){pcb1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void pcb1$begin(CallbackInfo ci){pcb1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void pcb1$finalPass(CallbackInfo ci){pcb1$drawOnce();}
}
