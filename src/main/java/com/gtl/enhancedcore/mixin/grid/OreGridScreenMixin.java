package com.gtl.enhancedcore.mixin.grid;

import com.gtl.enhancedcore.common.machine.ore.OreGridControls;
import com.gtl.enhancedcore.common.machine.ore.OrePanel;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the original toolbar and prevent click-through and history tooltips beneath the ME settings. */
@Mixin(targets = "com.gtl.enhancedcore.common.machine.ore.OreScreen", remap = false)
public abstract class OreGridScreenMixin {
    @Shadow @Final private OrePanel p;
    @ModifyExpressionValue(method = "layout", at = @At(value = "INVOKE",
            target = "Lcom/gtl/enhancedcore/common/machine/ore/OreScreen;toolbar()Z"))
    private boolean enhanced$gridTab(boolean clicked) { return clicked || OreGridControls.isOpen(p); }
}
