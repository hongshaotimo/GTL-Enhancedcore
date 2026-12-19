package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import org.gtlcore.gtlcore.common.machine.multiblock.electric.StorageMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value=StorageMachine.class,remap=false)
public abstract class NanoForgeSeriesStorageUiMixin {
    @Redirect(method="createUIWidget",at=@At(value="INVOKE",
            target="Lcom/lowdragmc/lowdraglib/gui/widget/WidgetGroup;addWidget(Lcom/lowdragmc/lowdraglib/gui/widget/Widget;)Lcom/lowdragmc/lowdraglib/gui/widget/WidgetGroup;"),
            require=1)
    private WidgetGroup enhanced$hideShelfOnlyAtTerminal(WidgetGroup ui, Widget slot) {
        return (Object)this instanceof NanoForgeSeriesMachine n && n.visualTier() == NanoForgeSeriesMachine.MAX
                ? ui : ui.addWidget(slot);
    }
}

