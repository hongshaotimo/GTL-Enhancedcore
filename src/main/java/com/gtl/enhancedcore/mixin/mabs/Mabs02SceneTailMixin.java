package com.gtl.enhancedcore.mixin.mabs;
import com.gtl.enhancedcore.client.renderer.Mabs02ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Mabs02SceneTailMixin implements Mabs02ScenePass {
    @Unique private Runnable mabs02$attachment;
    @Unique private boolean mabs02$drew;
    @Override public Runnable mabs02$install(Runnable next){
        mabs02$attachment=next;return next==null?null:this::mabs02$drawOnce;
    }
    @Unique private void mabs02$drawOnce(){
        var draw=mabs02$attachment;
        if(draw!=null&&!mabs02$drew){mabs02$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void mabs02$begin(CallbackInfo ci){mabs02$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void mabs02$finalPass(CallbackInfo ci){mabs02$drawOnce();}
}
