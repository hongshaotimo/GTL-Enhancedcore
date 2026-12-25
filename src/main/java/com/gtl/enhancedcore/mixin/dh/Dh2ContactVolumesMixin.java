package com.gtl.enhancedcore.mixin.dh;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Dh2Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Dh2ContactVolumesMixin {
    @Unique private final Dh2Contacts.Index enhancedcore$dh2Contacts=new Dh2Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$dh2Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$dh2Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$dh2Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$dh2Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$dh2Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$dh2Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$dh2Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$dh2Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$dh2Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$dh2Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
