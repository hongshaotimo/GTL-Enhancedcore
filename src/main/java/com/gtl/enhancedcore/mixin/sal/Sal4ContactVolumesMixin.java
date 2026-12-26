package com.gtl.enhancedcore.mixin.sal;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Sal4Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Sal4ContactVolumesMixin {
    @Unique private final Sal4Contacts.Index enhancedcore$sal4Contacts=new Sal4Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$sal4Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$sal4Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$sal4Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$sal4Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$sal4Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$sal4Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$sal4Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$sal4Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$sal4Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$sal4Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
