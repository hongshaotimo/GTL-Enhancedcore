package com.gtl.enhancedcore.mixin.se;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Se1Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Se1ContactVolumesMixin {
    @Unique private final Se1Contacts.Index enhancedcore$se1Contacts=new Se1Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$se1Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$se1Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$se1Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$se1Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$se1Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$se1Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$se1Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$se1Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$se1Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$se1Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
