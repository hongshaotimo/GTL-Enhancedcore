package com.gtl.enhancedcore.mixin.are;
import com.gtl.enhancedcore.client.renderer.Are1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Are1SceneTailMixin implements Are1ScenePass {
    @Unique private Runnable are1$attachment;
    @Unique private boolean are1$drew;
    @Override public Runnable are1$install(Runnable next){
        are1$attachment=next;return next==null?null:this::are1$drawOnce;
    }
    @Unique private void are1$drawOnce(){
        var draw=are1$attachment;
        if(draw!=null&&!are1$drew){are1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void are1$begin(CallbackInfo ci){are1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void are1$finalPass(CallbackInfo ci){are1$drawOnce();}
}
