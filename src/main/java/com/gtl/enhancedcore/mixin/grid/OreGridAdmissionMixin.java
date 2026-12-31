package com.gtl.enhancedcore.mixin.grid;

import com.gtl.enhancedcore.common.machine.ore.OreGridAccess;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.gtl.enhancedcore.common.machine.ore.OreEngine$Batch", remap = false)
public abstract class OreGridAdmissionMixin {
    // Long locals at the final allocation: previous, room, count, per-unit cost, fits.
    @Inject(method = "process", at = {
            @At(value = "INVOKE", target = "Lcom/gtl/enhancedcore/common/machine/ore/OreLink$Connection;take(Lappeng/api/stacks/AEKey;JZ)J"),
            @At(value = "NEW", target = "java/util/LinkedHashMap")
    }, cancellable = true, require = 2, allow = 2)
    private void enhanced$beforeOre(CallbackInfoReturnable<Long> cir,
            @Local(ordinal = 2) long count, @Local(ordinal = 3) long unit) {
        if (!OreGridAccess.allow(count, unit)) cir.setReturnValue(0L);
    }
}
