package com.gtl.enhancedcore.mixin.acv;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Acv1Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Acv1ContactVolumesMixin {
    @Unique private final Acv1Contacts.Index enhancedcore$acv1Contacts=new Acv1Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$acv1Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$acv1Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$acv1Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$acv1Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$acv1Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$acv1Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$acv1Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$acv1Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$acv1Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$acv1Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
