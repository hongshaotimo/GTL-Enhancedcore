package com.gtl.enhancedcore.mixin.hs;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Hs3Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Hs3ContactVolumesMixin {
    @Unique private final Hs3Contacts.Index enhancedcore$hs3Contacts=new Hs3Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$hs3Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$hs3Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$hs3Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$hs3Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$hs3Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$hs3Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$hs3Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$hs3Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$hs3Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$hs3Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
