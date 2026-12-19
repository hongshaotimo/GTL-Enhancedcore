package com.gtl.enhancedcore.client.preview;

import dev.ftb.mods.ftblibrary.icon.Icon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.Map;

/** A chapter image is also the native FTB link to the first quest in its group. */
public final class QuestSectionLabel {
    private static final Map<String, Component> LABELS = new HashMap<>();

    private QuestSectionLabel() {}

    public static boolean draw(String key, double aspect, Icon icon, GuiGraphics gui,
                               int x, int y, int width, int height) {
        // A chapter link can use the same quest as another section with a different caption.
        if (!key.startsWith("quest.gtl_enhancedcore.section.") && !key.startsWith("quest.gtl_enhancedcore.lv."))
            return false;
        if (!I18n.exists(key)) return false;
        var label = LABELS.computeIfAbsent(key, Component::translatable);
        var font = Minecraft.getInstance().font;
        int textWidth = font.width(label);
        // Let the rules shorten before the type. FTB draws the icon in a pre-scaled square.
        int space = (int) Math.round(aspect * 18);
        double fit = Math.min(1.0, (space - 25.0) / Math.max(1, textWidth));
        int occupied = (int) Math.ceil(textWidth * fit);
        int left = (space - occupied - 17) / 2;
        var pose = gui.pose();
        pose.pushPose();
        try {
            pose.translate(x + width * .5f, y + height * .5f, 0);
            // FTB already scaled each axis independently to the image rectangle.
            // Normalize both axes separately, otherwise the canvas stretches the glyphs.
            pose.scale(width / (float) space, height / 18f, 1);
            pose.translate(-space * .5f, -9, 0);
            gui.fill(0, 9, left - 3, 10, 0xAECEC3A4);
            gui.fill(space - left + 3, 9, space, 10, 0xAECEC3A4);
            icon.draw(gui, left, 2, 14, 14);
            pose.translate(left + 17, 9, 0);
            pose.scale((float) fit, (float) fit, 1);
            gui.drawString(font, label, 0, -4, 0xFFFFEAC0, true);
        } finally {
            pose.popPose();
        }
        return true;
    }
}
