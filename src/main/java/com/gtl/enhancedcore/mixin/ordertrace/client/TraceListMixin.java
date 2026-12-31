package com.gtl.enhancedcore.mixin.ordertrace.client;

import appeng.client.Point;
import appeng.client.gui.Tooltip;
import appeng.client.gui.style.Blitter;
import appeng.client.gui.widgets.CPUSelectionList;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.gtl.enhancedcore.client.ordertrace.TracePanel;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CPUSelectionList.class, remap = false)
abstract class TraceListMixin {
    @Shadow @Final private Blitter buttonBg;
    @Shadow private CraftingStatusMenu.CraftingCpuListEntry hitTestCpu(Point p) { throw new AssertionError(); }
    @Unique private final Map<Component, Component> trace$names = new HashMap<>();
    @Unique private Language trace$language;

    // AE renders the name at 80% scale, three pixels in from the slot edge. Keep the
    // original name intact for search, identification and the native hover tooltip.
    @ModifyExpressionValue(method = "drawBackgroundLayer", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/widgets/CPUSelectionList;getCpuName(Lappeng/menu/me/crafting/CraftingStatusMenu$CraftingCpuListEntry;)Lnet/minecraft/network/chat/Component;"), require = 1)
    private Component trace$fitName(Component name) {
        var language = Language.getInstance();
        if (language != trace$language || trace$names.size() >= 32) {
            trace$language = language;
            trace$names.clear();
        }
        var cached = trace$names.get(name);
        if (cached != null) return cached;
        var font = Minecraft.getInstance().font;
        int width = (buttonBg.getSrcWidth() - 6) * 5 / 4;
        if (width <= 0 || font.width(name) <= width) return name;
        var result = Component.empty();
        font.substrByWidth(name, Math.max(0, width - font.width("..."))).visit((style, value) -> {
            result.append(Component.literal(value).setStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        result.append("...");
        trace$names.put(name, result);
        return result;
    }

    @Inject(method = "getTooltip", at = @At("RETURN"), cancellable = true, require = 1)
    private void trace$tooltip(int x, int y, CallbackInfoReturnable<Tooltip> cir) {
        if (cir.getReturnValue() == null || !(Minecraft.getInstance().screen instanceof TracePanel.Host host)) return;
        var cpu = hitTestCpu(new Point(x, y));
        if (cpu == null) return;
        var first = host.trace$panel().summary(cpu);
        if (first == null) return;
        var lines = new ArrayList<Component>();
        lines.add(first);
        lines.addAll(cir.getReturnValue().getContent());
        cir.setReturnValue(new Tooltip(lines));
    }
}
