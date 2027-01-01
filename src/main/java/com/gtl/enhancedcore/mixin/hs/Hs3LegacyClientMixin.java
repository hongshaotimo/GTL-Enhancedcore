// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.mixin.hs;

import com.gtl.enhancedcore.common.hs.Hs3Site;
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
public abstract class Hs3LegacyClientMixin {
    @Inject(
        method = {"get"},
        at = {@At("HEAD")},
        cancellable = true,
        remap = false
    )
    private static void hs$replace(ResourceLocation var0, CallbackInfoReturnable<Object> var1) {
        if (Hs3Site.ID.equals(var0) && Hs3Site.enabled()) {
            var1.setReturnValue(null);
        }
    }
}
