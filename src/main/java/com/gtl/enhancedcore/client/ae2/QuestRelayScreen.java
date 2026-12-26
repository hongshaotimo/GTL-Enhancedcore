package com.gtl.enhancedcore.client.ae2;

import appeng.client.gui.Icon;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEParts;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.integration.ftbquests.QuestRelayBlock;
import com.gtl.enhancedcore.integration.ftbquests.QuestRelayMenu;
import com.gtl.enhancedcore.integration.ftbquests.QuestRelayOption;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;

import static com.gtl.enhancedcore.integration.ftbquests.QuestRelayMenu.*;
import static com.gtl.enhancedcore.integration.ftbquests.QuestRelayOption.*;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class QuestRelayScreen extends AbstractContainerScreen<QuestRelayMenu> {
    private static final ResourceLocation PANEL = new ResourceLocation("ae2", "textures/guis/background.png");
    private static final ResourceLocation CHECKS = new ResourceLocation("ae2", "textures/guis/checkbox.png");
    private static final int INK = 0xff29313b, MUTED = 0xff495462, LIGHT = 0xffeeeeee, DARK = 0xff66696d;
    // Keep the pointer's initial position (screen centre) out of the tooltip hit areas.
    private static final int LEFT = 128, RIGHT = 185, WIDTH = 56, FIRST = 74, PITCH = 21;
    private static final int REWARD_Y = 30, REMEMBER_Y = 162, FOOTER_Y = 187;
    private final ItemStack block = QuestRelayBlock.BLOCK.asStack();
    private final ItemStack reward = new ItemStack(Items.CHEST);
    private final ItemStack clock = new ItemStack(Items.CLOCK);
    private record Row(String name, ItemStack icon, QuestRelayOption items, QuestRelayOption fluids) {}
    private final Row[] rows = {
            new Row("storage", new ItemStack(AEBlocks.DRIVE.block()), STORED_ITEMS, STORED_FLUIDS),
            new Row("cpu", new ItemStack(AEBlocks.CRAFTING_STORAGE_1K.block()), CPU_ITEMS, CPU_FLUIDS),
            new Row("overlimit", new ItemStack(ForgeRegistries.ITEMS.getValue(
                    GTLEnhancedcore.id("overlimit_crafting_storage"))), OVERLIMIT_ITEMS, OVERLIMIT_FLUIDS),
            new Row("submit", AEParts.EXPORT_BUS.stack(), SUBMIT_ITEMS, SUBMIT_FLUIDS)
    };

    public QuestRelayScreen(QuestRelayMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 250;
        imageHeight = 212;
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(QuestRelayMenu.type(), QuestRelayScreen::new));
    }

    @Override protected void init() {
        super.init();
        // Leave room for the pack's two rows of FTB shortcuts at 320 x 240.
        if (topPos < 52) leftPos = Math.max(leftPos, Math.min(68, width - imageWidth - 2));
        addRenderableWidget(new Control(LEFT, REWARD_Y, DEPOSIT.id, DEPOSIT, "network"));
        addRenderableWidget(new Control(RIGHT, REWARD_Y, TO_INVENTORY, DEPOSIT, "inventory"));
        for (int i = 0; i < rows.length; i++) {
            var row = rows[i];
            int y = FIRST + i * PITCH;
            addRenderableWidget(new Control(LEFT, y, row.items.id, row.items, row.name + ".items"));
            addRenderableWidget(new Control(RIGHT, y, row.fluids.id, row.fluids, row.name + ".fluids"));
        }
        addRenderableWidget(new Control(LEFT, REMEMBER_Y, REMEMBER.id, REMEMBER, "record"));
        addRenderableWidget(new Control(RIGHT, REMEMBER_Y, STOP_REMEMBERING, REMEMBER, "skip"));
        addRenderableWidget(new Control(LEFT, FOOTER_Y, RESET, null, "reset"));
        addRenderableWidget(new Control(RIGHT, FOOTER_Y, -1, null, "done"));
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        g.blitNineSliced(PANEL, 0, 0, imageWidth, imageHeight, 5, 256, 256, 0, 0);
        g.renderItem(block, 10, 6);
        g.drawString(font, title, 31, 11, INK, false);
        var status = text(menu.inHand() ? "held" : menu.online() ? "online" : "offline");
        int x = imageWidth - 11 - font.width(status);
        int light = menu.inHand() ? 0xff6fdafa : menu.online() ? 0xff70ea99 : 0xffffbc5e;
        g.fill(x - 10, 12, x - 3, 19, 0xff484e57);
        g.fill(x - 9, 13, x - 4, 18, light);
        g.drawString(font, status, x, 11, MUTED, false);
        rule(g, 25);
        label(g, reward, "rewards", REWARD_Y);

        // Recessed AE list with the two native type filters as column headings.
        g.fill(8, 53, 242, 159, DARK);
        g.fill(9, 54, 242, 159, LIGHT);
        g.fill(9, 54, 241, FIRST, 0xffb3bac5);
        g.drawString(font, text("feature"), 15, 60, INK, false);
        heading(g, LEFT, Icon.TYPE_FILTER_ITEMS, "items");
        heading(g, RIGHT, Icon.TYPE_FILTER_FLUIDS, "fluids");
        for (int i = 0; i < rows.length; i++) {
            int y = FIRST + i * PITCH;
            g.fill(9, y, 241, y + PITCH, (i & 1) == 0 ? 0xffdddddd : 0xffd1d1d1);
            g.fill(9, y - 1, 241, y, 0xff93979c);
            label(g, rows[i].icon, rows[i].name, y);
        }
        g.fill(LEFT - 1, 54, LEFT, 158, 0xff989ca0);
        g.fill(RIGHT - 1, 54, RIGHT, 158, 0xff989ca0);
        label(g, clock, "remember", REMEMBER_Y);
        rule(g, 183);
        g.drawString(font, text(menu.inHand() ? "stack" : "auto_save"), 12, FOOTER_Y + 5, MUTED, false);
        g.pose().popPose();
    }

    private void rule(GuiGraphics g, int y) {
        g.fill(9, y, 241, y + 1, 0xff8c8e92);
        g.fill(9, y + 1, 241, y + 2, LIGHT);
    }

    private void heading(GuiGraphics g, int left, Icon icon, String key) {
        Component name = text(key);
        int x = left + (WIDTH - font.width(name) - 18) / 2;
        icon.getBlitter().dest(x, 56).blit(g);
        g.drawString(font, name, x + 18, 60, INK, false);
    }

    private void label(GuiGraphics g, ItemStack icon, String key, int y) {
        Icon.SLOT_BACKGROUND.getBlitter().dest(11, y + 1).blit(g);
        g.renderItem(icon, 12, y + 2);
        g.drawString(font, text(key), 33, y + 6, INK, false);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partial);
    }

    private final class Control extends AbstractButton {
        private final int action;
        private final QuestRelayOption option;
        private final boolean radio;

        Control(int x, int y, int action, QuestRelayOption option, String name) {
            super(leftPos + x, topPos + y, WIDTH, option == null ? 17 : 20, text(name));
            this.action = action;
            this.option = option;
            radio = option == DEPOSIT || option == REMEMBER;
            if (action >= 0) setTooltip(Tooltip.create(text(name + ".tip")));
        }

        @Override public void onPress() {
            if (action < 0) onClose();
            else if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }

        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x = getX(), y = getY();
            boolean focus = isHoveredOrFocused();
            boolean selected = option != null && (menu.enabled(option) == (action == option.id));
            if (option == null || radio) {
                g.fill(x, y, x + width, y + height, selected ? LIGHT : DARK);
                g.fill(x, y, x + width - 1, y + height - 1, selected ? DARK : LIGHT);
                g.fill(x + 1, y + 1, x + width - 1, y + height - 1,
                        focus ? 0xffd8e9f8 : selected ? 0xffa7c4d8 : 0xffd3d5d7);
                int left = x + (width - font.width(getMessage()) + (radio ? 16 : 0)) / 2;
                g.drawString(font, getMessage(), left, y + (height - 8) / 2, INK, false);
            } else if (focus) {
                g.fill(x, y, x + width, y + height, 0xffb9d6ea);
            }
            if (option != null) {
                int left = x + (width - 14 - (radio ? font.width(getMessage()) + 2 : 0)) / 2;
                g.blit(CHECKS, left, y + 3, (radio ? 28 : 0) + (focus ? 14 : 0), selected ? 14 : 0, 14, 14, 64, 64);
            }
        }
    }
}
