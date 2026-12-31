package com.gtl.enhancedcore.mixin.grid;

import com.gregtechceu.gtceu.api.gui.fancy.*;
import com.gtl.enhancedcore.common.grid.GridTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FancyMachineUIWidget.class, remap = false)
public abstract class GridTabsMixin {
    @Inject(method = "setupSideTabs", at = @At("TAIL"))
    private void enhanced$pages(IFancyUIProvider provider, CallbackInfo ci) {
        GridTab.attach(((FancyMachineUIWidget)(Object)this).getSideTabsWidget(), provider);
    }
}
