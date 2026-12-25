package com.gtl.enhancedcore.mixin.lcp;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Lcp1Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Lcp1ContactVolumesMixin {
    @Unique private final Lcp1Contacts.Index enhancedcore$lcp1Contacts=new Lcp1Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$lcp1Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$lcp1Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$lcp1Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$lcp1Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$lcp1Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$lcp1Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$lcp1Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$lcp1Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$lcp1Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$lcp1Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
