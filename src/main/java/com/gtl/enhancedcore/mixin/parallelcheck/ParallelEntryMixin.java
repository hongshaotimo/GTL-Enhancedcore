package com.gtl.enhancedcore.mixin.parallelcheck;

import com.gregtechceu.gtceu.api.gui.fancy.FancyMachineUIWidget;
import com.gtl.enhancedcore.common.parallelcheck.ParallelTab;
import com.lowdragmc.lowdraglib.gui.widget.*;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Client only. The GT tab's original packet carries its own subtab index, never a world target. */
@Mixin(value = ComponentPanelWidget.class, remap = false)
public abstract class ParallelEntryMixin {
    @Shadow protected abstract Style getStyleUnderMouse(double x, double y);

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void parallelCheck$go(double x, double y, int button, CallbackInfoReturnable<Boolean> cir) {
        var panel = (ComponentPanelWidget)(Object)this;
        if (button != 0 || !panel.isMouseOverElement(x, y) || panel.getGui() == null
                || !panel.getGui().entityPlayer.containerMenu.getCarried().isEmpty()
                || net.minecraft.client.gui.screens.Screen.hasShiftDown()) return;
        var style = getStyleUnderMouse(x, y);
        if (style == null || !ParallelTab.MARKER.equals(style.getInsertion())) return;
        for (Widget owner = panel; owner != null; owner = owner.getParent()) {
            if (!(owner instanceof FancyMachineUIWidget root)) continue;
            var tabs = root.getSideTabsWidget();
            for (var target : tabs.getSubTabs()) if (target instanceof ParallelTab) {
                int index = tabs.getSubTabs().indexOf(target);
                if (tabs.getOnTabSwitch() != null) tabs.getOnTabSwitch().accept(tabs.getSelectedTab(), target);
                tabs.selectTab(target);
                ((TabAction)(Object)tabs).parallelCheck$action(0, b -> b.writeVarInt(index));
                tabs.getOnTabClick().accept(target);
                cir.setReturnValue(true);
                return;
            }
            return;
        }
    }
}
