package com.gtl.enhancedcore.mixin.mc;

import com.gtl.enhancedcore.common.world.plot.PlotChunkGenerator;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Advertise the campus' own flat horizon on login and dimension travel, independent of the overworld. */
@Mixin(ServerLevel.class)
public abstract class CampusHorizonMixin {
    @Inject(method = "isFlat()Z", at = @At("RETURN"), cancellable = true, require = 1)
    private void enhancedcore$campusHorizon(CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ() && ((ServerLevel) (Object) this).getChunkSource().getGenerator()
                instanceof PlotChunkGenerator plot && plot.settings().isCampus()) result.setReturnValue(true);
    }
}
