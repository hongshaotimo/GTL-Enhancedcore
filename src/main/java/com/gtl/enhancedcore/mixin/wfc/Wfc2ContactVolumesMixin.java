package com.gtl.enhancedcore.mixin.wfc;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Wfc2Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Wfc2ContactVolumesMixin {
    @Unique private final Wfc2Contacts.Index wfc2$contacts=new Wfc2Contacts.Index();
    @Inject(method="track",at=@At("HEAD"),require=1) private void wfc2$track(MultiblockControllerMachine m,CallbackInfo ci){wfc2$contacts.track(m);}
    @Inject(method="untrack",at=@At("HEAD"),require=1) private void wfc2$untrack(MultiblockControllerMachine m,CallbackInfo ci){wfc2$contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD"),require=1) private void wfc2$refresh(CallbackInfoReturnable<long[]> ci){wfc2$contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true,require=1) private void wfc2$intersects(AABB b,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&wfc2$contacts.intersects(b))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true,require=1) private void wfc2$collision(BlockPos p,BlockState s,CallbackInfoReturnable<VoxelShape> ci){if(!s.isAir())return;var old=ci.getReturnValue();var out=wfc2$contacts.collision(p,old);if(out!=old)ci.setReturnValue(out);}
}
