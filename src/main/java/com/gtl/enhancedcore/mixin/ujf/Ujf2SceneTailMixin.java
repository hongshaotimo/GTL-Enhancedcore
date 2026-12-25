package com.gtl.enhancedcore.mixin.ujf;
import com.gtl.enhancedcore.client.renderer.Ujf2ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Ujf2SceneTailMixin implements Ujf2ScenePass {
    @Unique private Runnable ujf2$attachment;
    @Unique private boolean ujf2$drew;
    @Override public Runnable ujf2$install(Runnable next){
        ujf2$attachment=next;return next==null?null:this::ujf2$drawOnce;
    }
    public boolean ujf2$has(){return ujf2$attachment!=null;}
    public void ujf2$beforeGlass(){ujf2$drawOnce();}
    @Unique private void ujf2$drawOnce(){
        var draw=ujf2$attachment;
        if(draw!=null&&!ujf2$drew){ujf2$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void ujf2$begin(CallbackInfo ci){ujf2$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void ujf2$finalPass(CallbackInfo ci){ujf2$drawOnce();}
}
