package com.gtl.enhancedcore.mixin.grid;

import com.gtl.enhancedcore.common.machine.ore.OrePanel;
import com.gtl.enhancedcore.common.machine.ore.OreGridControls;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = OrePanel.class, remap = false)
public abstract class OreGridPanelMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void enhanced$oreSettings(CallbackInfo ci) {
        var panel = (OrePanel)(Object)this;
        panel.addWidget(new OreGridControls(panel));
    }
}
