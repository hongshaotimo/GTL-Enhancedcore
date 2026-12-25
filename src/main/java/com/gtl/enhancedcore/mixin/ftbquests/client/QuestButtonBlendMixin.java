package com.gtl.enhancedcore.mixin.ftbquests.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = QuestButton.class, remap = false)
public abstract class QuestButtonBlendMixin {
    // ImageIcon relies on the caller to enable blending. A preceding model or text flush
    // can disable it before the first visible button. FTB restores it only AFTER the icon.
    @Inject(method = "draw", at = @At("HEAD"), require = 1)
    private void enhancedcore$blendQuestShape(CallbackInfo ci) {
        RenderSystem.enableBlend();
    }
}
