package com.gtl.enhancedcore.mixin.mfh;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mfh.*;
import com.gtl.enhancedcore.client.renderer.Mfh1Dispatch;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
@Mixin(value=com.gtl.enhancedcore.client.renderer.GiantMachinePass.class,remap=false)
public abstract class Mfh1WorldMixin {
    @Shadow @Final private static Matrix4f VIEW;
    @Redirect(method="render",at=@At(value="INVOKE",target="Lcom/gtl/enhancedcore/client/renderer/ShellClient;any()Z"))
    private static boolean mfh$include(){return Mfh1Dispatch.any();}
    @Inject(method="shells",at=@At("HEAD")) private static void mfh$world(RenderLevelStageEvent e,DraconicVolumes v,boolean pack,float light,CallbackInfo ci){Mfh1Dispatch.world(e,VIEW,light);}
}