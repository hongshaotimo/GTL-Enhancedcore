package com.gtl.enhancedcore.mixin.vcm;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.vcm.*;
import com.gtl.enhancedcore.client.renderer.Vcm1Dispatch;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
@Mixin(value=com.gtl.enhancedcore.client.renderer.GiantMachinePass.class,remap=false)
public abstract class Vcm1WorldMixin {
    @Shadow @Final private static Matrix4f VIEW;
    @Inject(method="shells",at=@At("HEAD")) private static void vcm$world(RenderLevelStageEvent e,DraconicVolumes v,boolean pack,float light,CallbackInfo ci){Vcm1Dispatch.world(e,VIEW,light);}
}