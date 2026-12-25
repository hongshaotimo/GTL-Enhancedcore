package com.gtl.enhancedcore.mixin.icv;
import com.gtl.enhancedcore.client.renderer.Icv1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Icv1SceneTailMixin implements Icv1ScenePass {
    @Unique private Runnable icv1$attachment;
    @Unique private boolean icv1$drew;
    @Override public Runnable icv1$install(Runnable next){
        icv1$attachment=next;return next==null?null:this::icv1$drawOnce;
    }
    @Unique private void icv1$drawOnce(){
        var draw=icv1$attachment;
        if(draw!=null&&!icv1$drew){icv1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void icv1$begin(CallbackInfo ci){icv1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void icv1$finalPass(CallbackInfo ci){icv1$drawOnce();}
}
