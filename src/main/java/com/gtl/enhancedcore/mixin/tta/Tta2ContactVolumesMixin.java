package com.gtl.enhancedcore.mixin.tta;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Tta2Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Tta2ContactVolumesMixin {
    @Unique private final Tta2Contacts.Index enhancedcore$tta2Contacts=new Tta2Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$tta2Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$tta2Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$tta2Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$tta2Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$tta2Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$tta2Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$tta2Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$tta2Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$tta2Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$tta2Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
