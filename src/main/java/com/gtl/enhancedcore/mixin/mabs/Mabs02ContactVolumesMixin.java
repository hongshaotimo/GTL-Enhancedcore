package com.gtl.enhancedcore.mixin.mabs;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Mabs02Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Mabs02ContactVolumesMixin {
    @Unique private final Mabs02Contacts.Index enhancedcore$mabs02Contacts=new Mabs02Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$mabs02Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$mabs02Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$mabs02Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$mabs02Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$mabs02Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$mabs02Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$mabs02Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$mabs02Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$mabs02Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$mabs02Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
