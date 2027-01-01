// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.mixin.dfe;

import com.gtl.enhancedcore.common.dfe.Dfe1Site;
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
public abstract class Dfe1OldClientMixin {
    @Inject(
        method = {"get"},
        at = {@At("HEAD")},
        cancellable = true,
        remap = false
    )
    private static void dfe$replace(ResourceLocation var0, CallbackInfoReturnable<Object> var1) {
        if (Dfe1Site.ID.equals(var0) && Dfe1Site.enabled()) {
            var1.setReturnValue(null);
        }
    }
}
