
package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gtl.enhancedcore.common.registration.FusionCoreItems;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hide old standalone layouts, not the two actual tiered machines or their recipes. */
@Mixin(value = MultiblockMachineDefinition.class, remap = false)
public abstract class FusionLegacyPreviewMixin {
    @Unique private boolean fusion$legacy() {
        return FusionCoreItems.replacement(((MultiblockMachineDefinition)(Object)this).getId().toString()) != null;
    }

    @Inject(method = "isRenderXEIPreview", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhanced$noLegacyXei(CallbackInfoReturnable<Boolean> cir) {
        if (fusion$legacy()) cir.setReturnValue(false);
    }

    @Inject(method = "getMatchingShapes", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhanced$noLegacyShape(CallbackInfoReturnable<List<MultiblockShapeInfo>> cir) {
        if (fusion$legacy()) cir.setReturnValue(List.of());
    }
}
