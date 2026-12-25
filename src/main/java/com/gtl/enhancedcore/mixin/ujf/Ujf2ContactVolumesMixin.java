package com.gtl.enhancedcore.mixin.ujf;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Ujf2Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Ujf2ContactVolumesMixin {
    @Unique private final Ujf2Contacts.Index enhancedcore$ujf2Contacts=new Ujf2Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$ujf2Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$ujf2Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$ujf2Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$ujf2Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$ujf2Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$ujf2Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$ujf2Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$ujf2Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$ujf2Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$ujf2Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
