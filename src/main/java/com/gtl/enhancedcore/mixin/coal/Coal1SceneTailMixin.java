package com.gtl.enhancedcore.mixin.coal;
import com.gtl.enhancedcore.client.renderer.Coal1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Coal1SceneTailMixin implements Coal1ScenePass {
    @Unique private Runnable coal1$attachment;
    @Unique private boolean coal1$drew;
    @Override public Runnable coal1$install(Runnable next){
        coal1$attachment=next;return next==null?null:this::coal1$drawOnce;
    }
    public boolean coal1$has(){return coal1$attachment!=null;}
    public void coal1$beforeGlass(){coal1$drawOnce();}
    @Unique private void coal1$drawOnce(){
        var draw=coal1$attachment;
        if(draw!=null&&!coal1$drew){coal1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void coal1$begin(CallbackInfo ci){coal1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void coal1$finalPass(CallbackInfo ci){coal1$drawOnce();}
}
