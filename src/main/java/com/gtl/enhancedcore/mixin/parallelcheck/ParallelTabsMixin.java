package com.gtl.enhancedcore.mixin.parallelcheck;

import com.gregtechceu.gtceu.api.gui.fancy.*;
import com.gtl.enhancedcore.common.parallelcheck.ParallelTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FancyMachineUIWidget.class, remap = false, priority = 800)
public abstract class ParallelTabsMixin {
    @Inject(method = "setupSideTabs", at = @At("TAIL"))
    private void parallelCheck$tab(IFancyUIProvider home, CallbackInfo ci) {
        ParallelTab.attach(((FancyMachineUIWidget)(Object)this).getSideTabsWidget(), home);
    }
}
