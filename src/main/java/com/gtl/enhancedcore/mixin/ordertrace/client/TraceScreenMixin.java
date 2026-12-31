package com.gtl.enhancedcore.mixin.ordertrace.client;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.StackWithBounds;
import appeng.client.gui.me.crafting.CraftConfirmScreen;
import appeng.client.gui.me.crafting.CraftingCPUScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.menu.AEBaseMenu;
import com.gtl.enhancedcore.client.ordertrace.TracePanel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.gtlcore.gtlcore.mixin.ae2.gui.WidgetContainerAccessor;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value = {CraftingCPUScreen.class, CraftConfirmScreen.class}, remap = false, priority = 1100)
abstract class TraceScreenMixin extends AEBaseScreen<AEBaseMenu> implements TracePanel.Host {
    @Unique private TracePanel trace$panel;
    protected TraceScreenMixin(AEBaseMenu menu, Inventory player, Component title, ScreenStyle style) {
        super(menu, player, title, style);
    }
    @Override public TracePanel trace$panel() {
        if (trace$panel == null) trace$panel = new TracePanel(this, widgets);
        return trace$panel;
    }

    @Inject(method = "<init>", at = @At("TAIL"), require = 1)
    private void trace$create(CallbackInfo ci) {
        addToLeftToolbar(trace$panel().button());
    }

    @Inject(method = "updateBeforeRender", at = @At("TAIL"), require = 1)
    private void trace$prepare(CallbackInfo ci) {
        // The bulk action is the leftmost button. Use only unused space on its left
        // when a translation would scroll inside it. Keep all other hitboxes fixed.
        var pause = ((WidgetContainerAccessor)(Object)widgets).gtlcore$getWidgets().get("suspendAll");
        if (pause != null && pause.visible && pause.getWidth() > 0) {
            int spare = pause.getX() - getGuiLeft() - 8;
            int grow = Math.min(spare, font.width(pause.getMessage()) + 6 - pause.getWidth());
            if (grow > 0) {
                pause.setX(pause.getX() - grow);
                pause.setWidth(pause.getWidth() + grow);
            }
        }
        trace$panel.prepare();
        if (getStyle().getText().containsKey("cpuListTitle"))
            setTextHidden("cpuListTitle", trace$panel.compactTitle());
    }

    @Inject(method = "drawFG", at = @At("HEAD"), cancellable = true, require = 1)
    private void trace$draw(GuiGraphics g, int ox, int oy, int x, int y, CallbackInfo ci) {
        if (trace$panel.draw(g, x - ox, y - oy)) ci.cancel();
    }

    @Inject(method = "getStackUnderMouse", at = @At("HEAD"), cancellable = true, require = 1)
    private void trace$hideCovered(double x, double y, CallbackInfoReturnable<StackWithBounds> cir) {
        if (trace$panel != null && trace$panel.open()) cir.setReturnValue(null);
    }
}
