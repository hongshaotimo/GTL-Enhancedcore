package com.gtl.enhancedcore.mixin.mex;
import com.gtl.enhancedcore.client.renderer.Mex3ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Mex3SceneTailMixin implements Mex3ScenePass {
    @Unique private Runnable mex3$attachment;
    @Unique private boolean mex3$drew;
    @Override public Runnable mex3$install(Runnable next){
        mex3$attachment=next;return next==null?null:this::mex3$drawOnce;
    }
    @Unique private void mex3$drawOnce(){
        var draw=mex3$attachment;
        if(draw!=null&&!mex3$drew){mex3$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void mex3$begin(CallbackInfo ci){mex3$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void mex3$finalPass(CallbackInfo ci){mex3$drawOnce();}
}
