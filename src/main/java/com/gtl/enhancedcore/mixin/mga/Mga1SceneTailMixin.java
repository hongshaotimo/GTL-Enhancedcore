package com.gtl.enhancedcore.mixin.mga;
import com.gtl.enhancedcore.client.renderer.Mga1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Mga1SceneTailMixin implements Mga1ScenePass {
    @Unique private Runnable mga1$attachment;
    @Unique private boolean mga1$drew;
    @Override public Runnable mga1$install(Runnable next){
        mga1$attachment=next;return next==null?null:this::mga1$drawOnce;
    }
    public boolean mga1$has(){return mga1$attachment!=null;}
    public void mga1$beforeGlass(){mga1$drawOnce();}
    @Unique private void mga1$drawOnce(){
        var draw=mga1$attachment;
        if(draw!=null&&!mga1$drew){mga1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void mga1$begin(CallbackInfo ci){mga1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void mga1$finalPass(CallbackInfo ci){mga1$drawOnce();}
}
