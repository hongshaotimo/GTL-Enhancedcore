package com.gtl.enhancedcore.common.machine.ore;

import com.gtl.enhancedcore.common.grid.GridPanel;
import com.gtl.enhancedcore.common.grid.GridTab;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;

/** A sixth side icon, below the ore center's native five tabs. No AE slots or controls are relocated. */
public final class OreGridControls extends WidgetGroup {
    private final OrePanel parentPanel;
    private final GridPanel settings;
    public static boolean isOpen(OrePanel panel) { return panel.page == 6; }
    public OreGridControls(OrePanel panel) {
        super(0, 0, OrePanel.WIDTH, OrePanel.HEIGHT);
        parentPanel = panel;
        settings = new GridPanel(new GridTab(panel.machine, "settings"));
        settings.setSelfPosition(38, 31);
        settings.setVisible(false);
        addWidget(settings);
    }
    @Override public void drawInBackground(GuiGraphics g, int mx, int my, float partial) {
        boolean open = parentPanel.page == 6;
        settings.setVisible(open).setActive(open);
        int x = getPositionX(), y = getPositionY();
        boolean hot = mx >= x + 2 && mx < x + 22 && my >= y + 110 && my < y + 130;
        g.fill(x + 2, y + 110, x + 22, y + 130, open || hot ? 0xffbedffc : 0xffadb0c4);
        g.renderItem(Items.NAME_TAG.getDefaultInstance(), x + 4, y + 112);
        var title = Component.translatable("gtl_enhancedcore.grid.settings");
        if (open) {
            g.fill(x + 24, y + 4, x + 306, y + 223, 0xffcbccd4);
            String name = settings.committedName.isBlank() ? title.getString() : settings.committedName + " · " + title.getString();
            var font = Minecraft.getInstance().font;
            g.drawString(font, font.plainSubstrByWidth(name, 264), x + 34, y + 12, 0xff30303e, false);
        }
        if (hot && getGui() != null && getGui().getModularUIGui() != null)
            getGui().getModularUIGui().setHoverTooltip(java.util.List.of(title), ItemStack.EMPTY, null, null);
        super.drawInBackground(g, mx, my, partial);
    }
    @Override public boolean mouseClicked(double mx, double my, int button) {
        int x = (int)mx - getPositionX(), y = (int)my - getPositionY();
        if (x >= 2 && x < 22 && y >= 110 && y < 130) {
            parentPanel.showPage(parentPanel.page == 6 ? 0 : 6);
            return true;
        }
        if (parentPanel.page != 6 || x < 23) return false;
        super.mouseClicked(mx, my, button);
        return true;
    }
}
