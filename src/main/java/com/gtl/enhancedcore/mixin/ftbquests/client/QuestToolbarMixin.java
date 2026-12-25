package com.gtl.enhancedcore.mixin.ftbquests.client;

import dev.ftb.mods.ftblibrary.ui.Panel;
import dev.ftb.mods.ftblibrary.ui.SimpleButton;
import dev.ftb.mods.ftbquests.client.gui.quests.OtherButtonsPanelTop;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = OtherButtonsPanelTop.class, remap = false)
public abstract class QuestToolbarMixin {
    // The spyglass is GTLCore's only activation path. Filter after addWidgets and before
    // positioning so neither the control nor its hit box occupies a toolbar slot.
    @Inject(method = "alignWidgets", at = @At("HEAD"), require = 1)
    private void enhancedcore$omitMissingSearch(CallbackInfo ci) {
        ((Panel) (Object) this).getWidgets().removeIf(widget ->
                widget instanceof SimpleButton button && button.getTitle() != null
                        && button.getTitle().getContents() instanceof TranslatableContents label
                        && label.getKey().equals("button.gtlcore.ftbquests.highlight_missing"));
    }
}
