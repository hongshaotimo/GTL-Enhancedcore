package com.gtl.enhancedcore.mixin.coal;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Coal1Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Coal1ContactVolumesMixin {
    @Unique private final Coal1Contacts.Index enhancedcore$coal1Contacts=new Coal1Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$coal1Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$coal1Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$coal1Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$coal1Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$coal1Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$coal1Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$coal1Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$coal1Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$coal1Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$coal1Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
