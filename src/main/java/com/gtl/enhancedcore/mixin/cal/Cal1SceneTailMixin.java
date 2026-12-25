package com.gtl.enhancedcore.mixin.cal;
import com.gtl.enhancedcore.client.renderer.Cal1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some native JEI caches use no canonical translucent stage. Retain the earlier pass if it
 * ran, otherwise draw exactly once while the scene's real matrices and depth are active. */
@Mixin(value=WorldSceneRenderer.class,remap=false)
public abstract class Cal1SceneTailMixin implements Cal1ScenePass {
    @Unique private Runnable cal1$attachment;
    @Unique private boolean cal1$drew;
    @Override public Runnable cal1$install(Runnable next){
        cal1$attachment=next;return next==null?null:this::cal1$drawOnce;
    }
    @Unique private void cal1$drawOnce(){
        var draw=cal1$attachment;
        if(draw!=null&&!cal1$drew){cal1$drew=true;draw.run();}
    }
    @Inject(method="drawWorld",at=@At("HEAD")) private void cal1$begin(CallbackInfo ci){cal1$drew=false;}
    @Inject(method="drawWorld",at=@At("TAIL")) private void cal1$finalPass(CallbackInfo ci){cal1$drawOnce();}
}
