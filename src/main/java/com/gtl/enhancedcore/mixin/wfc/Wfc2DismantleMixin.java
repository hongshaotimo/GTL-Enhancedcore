package com.gtl.enhancedcore.mixin.wfc;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gtl.enhancedcore.common.structure.Wfc2Site;
import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(targets="com.gtl.enhancedcore.common.performance.TerminalDismantleTasks$Job",remap=false)
public abstract class Wfc2DismantleMixin {
    @Shadow @Final private IMultiController controller;
    @Shadow @Final private ServerLevel level;
    @Unique private boolean wfc2$loggedOwner,wfc2$loggedShared;
    @Inject(method="remove",at=@At("HEAD"),cancellable=true,require=1)
    private void wfc2$preserveShared(BlockPos pos,BlockState state,CallbackInfoReturnable<Boolean> cir){
        if(!Wfc2Site.ID.equals(controller.self().getDefinition().getId()))return;
        if(!wfc2$loggedOwner){wfc2$loggedOwner=true;GTLEnhancedcore.LOGGER.info("WFC-2 terminal dismantle owner {} live replacement {}",controller.self().getPos(),Wfc2Site.matches(controller.self()));}
        if(Wfc2Site.referencedByAnother(controller,level,pos)){
            if(!wfc2$loggedShared){wfc2$loggedShared=true;GTLEnhancedcore.LOGGER.info("WFC-2 terminal retained shared fixed cell {}",pos);}
            cir.setReturnValue(false);
        }
    }
}
