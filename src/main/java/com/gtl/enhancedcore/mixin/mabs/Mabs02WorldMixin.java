package com.gtl.enhancedcore.mixin.mabs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mabs.*;
import com.gtl.enhancedcore.client.renderer.Mabs02Dispatch;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
@Mixin(value=com.gtl.enhancedcore.client.renderer.GiantMachinePass.class,remap=false)
public abstract class Mabs02WorldMixin {
    @Shadow @Final private static Matrix4f VIEW;
    @Inject(method="shells",at=@At("HEAD")) private static void mabs$world(RenderLevelStageEvent e,DraconicVolumes v,boolean pack,float light,CallbackInfo ci){Mabs02Dispatch.world(e,VIEW,light);}
}