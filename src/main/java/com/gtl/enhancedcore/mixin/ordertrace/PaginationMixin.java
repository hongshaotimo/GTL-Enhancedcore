package com.gtl.enhancedcore.mixin.ordertrace;

import com.gtl.enhancedcore.common.ordertrace.TracePages;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import com.lowdragmc.lowdraglib.side.item.IItemTransfer;
import org.gtlcore.gtlcore.common.machine.multiblock.part.PaginationUIManager;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PaginationUIManager.class, remap = false)
abstract class PaginationMixin {
    @Shadow @Final private IItemTransfer patternInventory;
    @Shadow @Final private int maxPatternCount;
    @Shadow @Final private int rowsPerPage;
    @Shadow @Final private int patternsPerRow;
    @Shadow private int currentPageIndex;

    @Inject(method = "createPaginationUI", at = @At("HEAD"), require = 1)
    private void trace$page(CallbackInfoReturnable<WidgetGroup> cir) {
        int slot = TracePages.take(patternInventory);
        if (slot >= 0 && slot < maxPatternCount && rowsPerPage > 0 && patternsPerRow > 0)
            currentPageIndex = slot / (rowsPerPage * patternsPerRow);
    }
}
