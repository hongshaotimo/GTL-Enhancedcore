package com.gtl.enhancedcore.mixin.ujf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.ujf.*;
import com.gtl.enhancedcore.client.renderer.Ujf2Dispatch;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
@Mixin(value=com.gtl.enhancedcore.client.renderer.GiantMachinePass.class,remap=false)
public abstract class Ujf2WorldMixin {
    @Shadow @Final private static Matrix4f VIEW;
    @Inject(method="shells",at=@At("HEAD")) private static void ujf$world(RenderLevelStageEvent e,DraconicVolumes v,boolean pack,float light,CallbackInfo ci){Ujf2Dispatch.world(e,VIEW,light);}
}