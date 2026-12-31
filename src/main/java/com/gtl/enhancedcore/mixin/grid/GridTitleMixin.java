package com.gtl.enhancedcore.mixin.grid;

import com.gregtechceu.gtceu.api.gui.fancy.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.grid.GridInsights;
import com.gtl.enhancedcore.common.grid.GridTitle;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TitleBarWidget.class, remap = false)
public abstract class GridTitleMixin {
    @Unique private GridTitle enhanced$title;
    @Inject(method = "<init>", at = @At("RETURN"))
    private void enhanced$sync(CallbackInfo ci) {
        var title = (TitleBarWidget)(Object)this;
        enhanced$title = new GridTitle(title);
        title.addWidget(enhanced$title);
    }
    @Inject(method = "updateState", at = @At("HEAD"))
    private void enhanced$provider(IFancyUIProvider provider, boolean back, boolean pages, CallbackInfo ci) {
        enhanced$title.track(provider, back, pages);
    }
    @ModifyExpressionValue(method = "updateState", at = @At(value = "INVOKE",
            target = "Lcom/gregtechceu/gtceu/api/gui/fancy/IFancyUIProvider;getTitle()Lnet/minecraft/network/chat/Component;"))
    private Component enhanced$label(Component original, IFancyUIProvider provider, boolean back, boolean pages) {
        if (provider instanceof MetaMachine machine) {
            String value = GridInsights.customName(machine);
            if (!value.isEmpty()) return Component.literal(value);
        }
        return original;
    }
}
