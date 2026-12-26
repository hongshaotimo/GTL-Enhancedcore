package com.gtl.enhancedcore.mixin.performance;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Each level owns its volume index. Before the first registration there are
 * no owners to refresh. Never turn this off again: detached owners can still
 * carry pending mesh invalidations, clocks or collision cleanup. */
@Mixin(value = DraconicVolumes.class, priority = 1200, remap = false)
public abstract class VolumeTickMixin {
    @Unique private volatile boolean enhancedcore$hadVolumeOwner;

    @Inject(method = "track", at = @At("HEAD"), require = 1)
    private void enhancedcore$noteRegistration(MultiblockControllerMachine machine, CallbackInfo callback) {
        enhancedcore$hadVolumeOwner = true;
    }

    // Only skip the server's otherwise empty update() call. Never cancel the
    // level tick, client rebuild queries or end-of-tick network bookkeeping.
    @WrapOperation(method = "tickLevel", at = @At(value = "INVOKE",
            target = "Lcom/gtl/enhancedcore/common/structure/DraconicVolumes;update()[J"), require = 1)
    private static long[] enhancedcore$refreshRegistered(DraconicVolumes volumes, Operation<long[]> refresh) {
        if (!((VolumeTickMixin) (Object) volumes).enhancedcore$hadVolumeOwner) return null;
        return refresh.call(volumes);
    }
}
