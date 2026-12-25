package com.gtl.enhancedcore.mixin.lgc;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Lgc1Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Lgc1ContactVolumesMixin implements Lgc1Contacts.Access {
    @Unique private final Lgc1Contacts.Index enhancedcore$lgc1Contacts=new Lgc1Contacts.Index();
    @Override public Lgc1Contacts.Index enhancedcore$lgc1Index(){return enhancedcore$lgc1Contacts;}
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$lgc1Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$lgc1Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$lgc1Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$lgc1Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$lgc1Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$lgc1Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$lgc1Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$lgc1Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$lgc1Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$lgc1Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
