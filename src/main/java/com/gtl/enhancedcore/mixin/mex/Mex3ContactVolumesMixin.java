package com.gtl.enhancedcore.mixin.mex;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Mex3Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Mex3ContactVolumesMixin {
    @Unique private final Mex3Contacts.Index enhancedcore$mex3Contacts=new Mex3Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$mex3Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$mex3Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$mex3Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$mex3Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$mex3Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$mex3Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$mex3Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$mex3Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$mex3Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$mex3Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
