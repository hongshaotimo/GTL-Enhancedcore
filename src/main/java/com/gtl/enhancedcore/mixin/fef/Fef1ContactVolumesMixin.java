package com.gtl.enhancedcore.mixin.fef;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Fef1Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Fef1ContactVolumesMixin {
    @Unique private final Fef1Contacts.Index enhancedcore$fef1Contacts=new Fef1Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$fef1Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$fef1Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$fef1Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$fef1Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$fef1Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$fef1Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$fef1Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$fef1Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$fef1Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$fef1Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
