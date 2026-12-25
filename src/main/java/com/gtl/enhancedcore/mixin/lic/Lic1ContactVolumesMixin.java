package com.gtl.enhancedcore.mixin.lic;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Lic1Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Lic1ContactVolumesMixin {
    @Unique private final Lic1Contacts.Index enhancedcore$lic1Contacts=new Lic1Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$lic1Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$lic1Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$lic1Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$lic1Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$lic1Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$lic1Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$lic1Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$lic1Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$lic1Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$lic1Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
