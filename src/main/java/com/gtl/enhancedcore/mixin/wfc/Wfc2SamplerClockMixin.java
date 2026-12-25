package com.gtl.enhancedcore.mixin.wfc;
import com.gtl.enhancedcore.client.renderer.Wfc2PoseBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.OrbitalStationMotion",remap=false)
public abstract class Wfc2SamplerClockMixin {
    @Inject(method="sampler",at=@At("HEAD"),cancellable=true,require=1)
    private void wfc2$pose(long tick,float partial,boolean allow,boolean working,long pulse,CallbackInfoReturnable<Object> ci){
        Object p=Wfc2PoseBridge.pose(tick,partial,allow);if(p!=null)ci.setReturnValue(p);
    }
}
