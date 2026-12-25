package com.gtl.enhancedcore.mixin.cfr02;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Cfr02Contacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Cfr02ContactMixin {
    @Unique private final Cfr02Contacts.Index enhancedcore$cfr02Contacts=new Cfr02Contacts.Index();
    @Inject(method="track",at=@At("HEAD")) private void enhancedcore$cfr02Track(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$cfr02Contacts.track(m);}
    @Inject(method="removeShell",at=@At("HEAD")) private void enhancedcore$cfr02Forget(MultiblockControllerMachine m,CallbackInfo ci){enhancedcore$cfr02Contacts.remove(m);}
    @Inject(method="update",at=@At("HEAD")) private void enhancedcore$cfr02Refresh(CallbackInfoReturnable<long[]> ci){enhancedcore$cfr02Contacts.refresh();}
    @Inject(method="intersects",at=@At("RETURN"),cancellable=true) private void enhancedcore$cfr02Broad(AABB box,CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&enhancedcore$cfr02Contacts.intersects(box))ci.setReturnValue(true);}
    @Inject(method="collision",at=@At("RETURN"),cancellable=true) private void enhancedcore$cfr02Surface(BlockPos pos,BlockState state,CallbackInfoReturnable<VoxelShape> ci){
        if(!state.isAir())return;VoxelShape original=ci.getReturnValue();VoxelShape merged=enhancedcore$cfr02Contacts.collision(pos,original);if(merged!=original)ci.setReturnValue(merged);
    }
}
