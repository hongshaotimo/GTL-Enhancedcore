package com.gtl.enhancedcore.mixin.asl;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Asl1Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Asl1ContactVolumesMixin {
    @Unique private final Asl1Contacts.Index enhancedcore$asl1Contacts=new Asl1Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$asl1Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$asl1Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$asl1Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$asl1Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$asl1Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$asl1Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$asl1Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$asl1Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$asl1Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$asl1Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
