package com.gtl.enhancedcore.mixin.ct;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Ct1Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Ct1ContactVolumesMixin {
    @Unique private final Ct1Contacts.Index enhancedcore$ct1Contacts=new Ct1Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$ct1Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$ct1Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$ct1Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$ct1Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$ct1Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$ct1Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$ct1Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$ct1Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$ct1Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$ct1Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
