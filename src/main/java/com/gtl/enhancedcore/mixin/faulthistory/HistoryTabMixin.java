package com.gtl.enhancedcore.mixin.faulthistory;

import com.gregtechceu.gtceu.api.gui.fancy.*;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.faulthistory.FaultTab;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An actual subtab, after the existing grid/parallel entries. Never draws over another button. */
@Mixin(value = FancyMachineUIWidget.class, remap = false, priority = 750)
public abstract class HistoryTabMixin {
    @Unique private FaultTab fault$tab;
    @Inject(method = "setupSideTabs", at = @At("TAIL"))
    private void fault$attach(IFancyUIProvider home, CallbackInfo ci) {
        if (!(home instanceof WorkableMultiblockMachine m)) return;
        var root = (FancyMachineUIWidget)(Object)this;
        if (fault$tab == null) {
            fault$tab = new FaultTab(m);
            root.addWidget(fault$tab.badge());
        }
        root.getSideTabsWidget().attachSubTab(fault$tab);
    }
}
