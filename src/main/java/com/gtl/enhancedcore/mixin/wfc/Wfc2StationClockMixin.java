package com.gtl.enhancedcore.mixin.wfc;
import com.gtl.enhancedcore.client.renderer.OrbitalRenderer;
import com.gtl.enhancedcore.client.renderer.Wfc2PoseBridge;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell;
import com.gtl.enhancedcore.common.structure.Wfc2Site;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value=OrbitalRenderer.class,remap=false)
public abstract class Wfc2StationClockMixin {
    @Inject(method="station",at=@At("HEAD"),require=1)
    private static void wfc2$begin(RenderLevelStageEvent event,@Coerce Object scope,OrbitalMachineShell shell,Matrix4f view,Matrix4f proj,boolean effects,float partial,float light,CallbackInfo ci){
        if(shell.spec==OrbitalMachineShell.Spec.SAMPLER&&Wfc2Site.matches(shell.machine))Wfc2PoseBridge.OWNER.set(shell.machine);else Wfc2PoseBridge.OWNER.remove();
    }
    @Inject(method="station",at=@At("RETURN"),require=1)
    private static void wfc2$end(CallbackInfo ci){Wfc2PoseBridge.OWNER.remove();}
}
