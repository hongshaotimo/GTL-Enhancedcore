// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.mixin.dh;

import com.gtl.enhancedcore.common.dh.Dh2Site;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(
    targets = {"com.gtl.enhancedcore.client.renderer.machine.UhvLayout"},
    remap = false
)
public abstract class Dh2LegacyClientMixin {
    @Inject(
        method = {"get"},
        at = {@At("HEAD")},
        cancellable = true,
        remap = false
    )
    private static void dh$replace(ResourceLocation var0, CallbackInfoReturnable<Object> var1) {
        if (Dh2Site.ID.equals(var0) && Dh2Site.enabled()) {
            var1.setReturnValue(null);
        }
    }
}
