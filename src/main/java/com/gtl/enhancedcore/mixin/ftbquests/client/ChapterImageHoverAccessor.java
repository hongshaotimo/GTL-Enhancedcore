package com.gtl.enhancedcore.mixin.ftbquests.client;

import dev.ftb.mods.ftbquests.quest.ChapterImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** Read the image's editable hover lines for its caption. */
@Mixin(value = ChapterImage.class, remap = false)
public interface ChapterImageHoverAccessor {
    @Accessor("hover")
    List<String> enhancedcore$getQuestHover();
}
