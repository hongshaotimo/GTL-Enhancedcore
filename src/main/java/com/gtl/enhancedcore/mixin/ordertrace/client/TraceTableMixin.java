package com.gtl.enhancedcore.mixin.ordertrace.client;

import appeng.api.stacks.AEKey;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.me.crafting.AbstractTableRenderer;
import com.gtl.enhancedcore.client.ordertrace.TracePanel;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AbstractTableRenderer.class, remap = false)
abstract class TraceTableMixin {
    @Shadow @Final protected AEBaseScreen<?> screen;
    @Shadow @Final private int x;
    @Shadow @Final private int y;
    @Shadow @Final private int rows;

    // On return from a provider, the local page can be visible before the first table render.
    @Inject(method = "<init>", at = @At("TAIL"), require = 1)
    private void trace$area(CallbackInfo ci) {
        if (screen instanceof TracePanel.Host host) host.trace$panel().bounds(x, y, rows);
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/me/crafting/AbstractTableRenderer;getEntryOverlayColor(Ljava/lang/Object;)I"), require = 1)
    private void trace$mark(GuiGraphics g, int mx, int my, List<?> entries, int offset, CallbackInfo ci,
                            @Local(name = "cellX") int left, @Local(name = "cellY") int top,
                            @Local(name = "entryStack") AEKey key) {
        if (screen instanceof TracePanel.Host host) host.trace$panel().cell(g, key, left, top);
    }

    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/me/crafting/AbstractTableRenderer;getEntryTooltip(Ljava/lang/Object;)Ljava/util/List;"), require = 1)
    private List<Component> trace$tooltip(List<Component> original, @Local(name = "entryStack") AEKey key) {
        return screen instanceof TracePanel.Host host ? host.trace$panel().tooltip(original, key) : original;
    }
}
