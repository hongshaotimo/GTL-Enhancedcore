package com.gtl.enhancedcore.mixin.bsl;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Bsl1Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Bsl1ContactVolumesMixin {
    @Unique private final Bsl1Contacts.Index enhancedcore$bsl1Contacts=new Bsl1Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$bsl1Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$bsl1Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$bsl1Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$bsl1Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$bsl1Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$bsl1Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$bsl1Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$bsl1Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$bsl1Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$bsl1Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
