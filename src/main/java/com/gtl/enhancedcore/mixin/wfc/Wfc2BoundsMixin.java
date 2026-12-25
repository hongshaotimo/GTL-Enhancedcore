package com.gtl.enhancedcore.mixin.wfc;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(value=OrbitalMachineShell.Spec.class,remap=false)
public abstract class Wfc2BoundsMixin {
    @Inject(method="bounds",at=@At("HEAD"),cancellable=true,require=1)
    private void wfc2$bounds(DraconicModel.Placement p,CallbackInfoReturnable<AABB> ci) {
        if((Object)this!=OrbitalMachineShell.Spec.SAMPLER)return;
        var lo=new Vector3f();var hi=new Vector3f();
        p.basis().scale(-1,1,-1).transformAab(new Vector3f(-6.5f,-3.5f,-10.5f),new Vector3f(6.5f,13.5f,.5f),lo,hi);
        ci.setReturnValue(new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(p.center()));
    }
}
