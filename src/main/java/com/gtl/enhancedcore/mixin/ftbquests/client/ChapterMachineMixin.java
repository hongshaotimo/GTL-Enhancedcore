package com.gtl.enhancedcore.mixin.ftbquests.client;

import com.gtl.enhancedcore.client.preview.QuestMachinePreview;
import com.gtl.enhancedcore.client.preview.QuestSectionLabel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ftb.mods.ftblibrary.icon.Icon;
import dev.ftb.mods.ftbquests.client.gui.quests.ChapterImageButton;
import dev.ftb.mods.ftbquests.quest.ChapterImage;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ChapterImageButton.class, remap = false)
public abstract class ChapterMachineMixin {
    @Shadow @Final private ChapterImage chapterImage;

    // Both centered and corner-aligned canvas images. Leave FTB selection, tooltip and click handling intact.
    @WrapOperation(method = "draw", at = @At(value = "INVOKE",
            target = "Ldev/ftb/mods/ftblibrary/icon/Icon;draw(Lnet/minecraft/client/gui/GuiGraphics;IIII)V"),
            require = 2, remap = false)
    private void enhanced$drawChapterArt(Icon icon, GuiGraphics gui, int x, int y, int width, int height,
                                          Operation<Void> original) {
        String click = chapterImage.getClick();
        if (click != null && click.startsWith("#")) {
            if (chapterImage.getWidth() > 2 * chapterImage.getHeight()) {
                var hover = ((ChapterImageHoverAccessor) (Object) chapterImage).enhancedcore$getQuestHover();
                if (!hover.isEmpty() && chapterImage.getHeight() > 0 && QuestSectionLabel.draw(
                        hover.get(0), chapterImage.getWidth() / chapterImage.getHeight(),
                        icon, gui, x, y, width, height)) return;
            } else if (chapterImage.getWidth() >= 3 && QuestMachinePreview.draw(
                    chapterImage.getChapter().getId(), click, gui, x, y, width, height)) return;
        }
        original.call(icon, gui, x, y, width, height);
    }
}
