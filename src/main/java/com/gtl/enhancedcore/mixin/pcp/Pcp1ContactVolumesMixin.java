package com.gtl.enhancedcore.mixin.pcp;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Pcp1Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Pcp1ContactVolumesMixin {
    @Unique private final Pcp1Contacts.Index enhancedcore$pcp1Contacts=new Pcp1Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$pcp1Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$pcp1Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$pcp1Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$pcp1Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$pcp1Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$pcp1Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$pcp1Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$pcp1Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$pcp1Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$pcp1Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
