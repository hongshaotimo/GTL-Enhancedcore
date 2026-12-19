package com.gtl.enhancedcore.mixin.ftbquests.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ftb.mods.ftbquests.client.gui.quests.ViewQuestPanel;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = ViewQuestPanel.class, remap = false)
public abstract class EmptyQuestPanelMixin {
    @WrapMethod(method = "addWidgets()V", remap = false)
    private void enhanced$skipClosedDescription(Operation<Void> original) {
        ViewQuestPanel panel = (ViewQuestPanel) (Object) this;
        if (panel.getViewedQuest() == null && ModList.get().isLoaded("quest_enhance")) {
            // FTB 2001.4.22 resets the empty panel to this rectangle and returns.
            // Quest Enhance 3.15 reads the cleared quest before that guard on every close.
            panel.setPosAndSize(-1, -1, 1, 1);
            return;
        }
        original.call();
    }
}
