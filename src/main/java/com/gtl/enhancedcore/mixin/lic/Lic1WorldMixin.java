package com.gtl.enhancedcore.mixin.lic;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.lic.*;
import com.gtl.enhancedcore.client.renderer.Lic1Dispatch;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
@Mixin(value=com.gtl.enhancedcore.client.renderer.GiantMachinePass.class,remap=false)
public abstract class Lic1WorldMixin {
    @Shadow @Final private static Matrix4f VIEW;
    @Inject(method="shells",at=@At("HEAD")) private static void lic$world(RenderLevelStageEvent e,DraconicVolumes v,boolean pack,float light,CallbackInfo ci){Lic1Dispatch.world(e,VIEW,light);}
}