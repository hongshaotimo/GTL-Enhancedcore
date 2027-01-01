package com.gtl.enhancedcore.mixin.gtlcore.client;

import com.gtl.enhancedcore.client.preview.LazyMultiblockPreviewWidget;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import org.gtlcore.gtlcore.integration.jei.PreviewJeiTransfer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Core fix2 resolves the widget in preview(), before bind() receives the result. */
@Mixin(value = PreviewJeiTransfer.class, remap = false)
public abstract class LazyPreviewJeiTransferMixin {
    @ModifyExpressionValue(
            method = "preview(Lcom/gregtechceu/gtceu/integration/jei/multipage/MultiblockInfoWrapper;)Lorg/gtlcore/gtlcore/api/gui/PatternPreviewWidget;",
            at = @At(value = "INVOKE", target = "Lcom/gregtechceu/gtceu/integration/jei/multipage/MultiblockInfoWrapper;getWidget()Lcom/lowdragmc/lowdraglib/gui/widget/Widget;"),
            require = 1, allow = 1)
    private static Widget enhanced$readyTransferWidget(Widget widget) {
        if (widget instanceof LazyMultiblockPreviewWidget lazy) {
            var ready = lazy.readyTransferWidget();
            if (ready != null) return ready;
        }
        return widget;
    }
}
