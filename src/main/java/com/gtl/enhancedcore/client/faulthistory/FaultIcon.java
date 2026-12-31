package com.gtl.enhancedcore.client.faulthistory;

import com.gtl.enhancedcore.common.faulthistory.FaultTab;
import com.lowdragmc.lowdraglib.gui.texture.IGuiTexture;
import net.minecraft.client.gui.GuiGraphics;

/** Native 16-pixel dial with a counter-clockwise arrow and an optional corner mark. */
public record FaultIcon(FaultTab tab) implements IGuiTexture {
    private static final String[] DIAL = {
            "      ######    ",
            "    ##++++++##  ",
            " # #++......++# ",
            " #+#..  ##  ..# ",
            " #++#.  ##   .+#",
            " ####.  ##   .+#",
            "        ##   .+#",
            "        ###  .+#",
            " ++      ### .+#",
            " #+.      #  .+#",
            " #+.         .+#",
            "  #+..     ..+# ",
            "   #++.....++#  ",
            "    ##+++++##   ",
            "      #####     ",
            "                "};
    @Override public void draw(GuiGraphics g, int mx, int my, float x, float y, int width, int height) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(width / 16f, height / 16f, 1);
        for (int row = 0; row < DIAL.length; row++) {
            String line = DIAL[row];
            for (int at = 0; at < line.length();) {
                int start = at;
                char c = line.charAt(at++);
                while (at < line.length() && line.charAt(at) == c) at++;
                if (c != ' ') g.fill(start, row, at, row + 1, c == '#' ? 0xff42494f : c == '+' ? 0xff88929a : 0xffe4e7e8);
            }
        }
        if (tab.mark() == 2) {
            g.fill(12, 8, 16, 16, 0xff553919);
            g.fill(13, 9, 15, 12, 0xffffcf52);
            g.fill(13, 13, 15, 15, 0xffffcf52);
        } else if (tab.mark() == 1) {
            g.fill(11, 11, 16, 16, 0xff29504d);
            g.fill(12, 12, 15, 15, 0xff81d4b5);
        }
        g.pose().popPose();
    }
}
