package com.gtl.enhancedcore.mixin.cri;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Cri1Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Cri1ContactVolumesMixin {
    @Unique private final Cri1Contacts.Index enhancedcore$cri1Contacts=new Cri1Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$cri1Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$cri1Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$cri1Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$cri1Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$cri1Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$cri1Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$cri1Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$cri1Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$cri1Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$cri1Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
