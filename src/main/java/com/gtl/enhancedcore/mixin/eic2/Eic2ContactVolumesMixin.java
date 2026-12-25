package com.gtl.enhancedcore.mixin.eic2;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Eic2Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Eic2ContactVolumesMixin {
    @Unique private final Eic2Contacts.Index enhancedcore$eic2Contacts=new Eic2Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$eic2Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$eic2Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$eic2Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$eic2Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$eic2Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$eic2Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$eic2Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$eic2Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$eic2Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$eic2Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
