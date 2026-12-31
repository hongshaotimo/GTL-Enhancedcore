package com.gtl.enhancedcore.client.builder;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.builder.BuilderMenu;
import com.gtl.enhancedcore.common.builder.BuilderMotion;
import com.gtl.enhancedcore.common.builder.BuilderRegistration;
import com.gtl.enhancedcore.common.builder.BuilderWire;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.List;
import java.util.Locale;

import static com.gtl.enhancedcore.common.builder.BuilderMenu.*;
import static com.gtl.enhancedcore.common.builder.BuilderMotion.Phase;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BuilderScreen extends AbstractContainerScreen<BuilderMenu> {
    private static final ResourceLocation TERMINAL = new ResourceLocation("ae2", "textures/guis/terminal.png");
    private static final ResourceLocation STATES = new ResourceLocation("ae2", "textures/guis/states.png");
    private static final int PANEL = 0xffc4c4c4, EDGE = 0xff656565, PAPER = 0xffeeeeee, INK = 0xff212c36;
    private static final int ACCENT = 0xff377ba0, SOFT = 0xff455768;
    private static final ResourceLocation ATLAS = GTLEnhancedcore.id("textures/gui/builder_forms.png");
    private static final BuilderMotion.Form[] FORMS = BuilderMotion.Form.values();
    private static final int MAIN_Y = 67, LIST_Y = 101, NET_Y = 48, FOOT = 195;
    private static final int LIST_PITCH = 17, NET_PITCH = 28;
    private enum Panel { MAIN, FORMS, NETWORKS }
    private Panel panel = Panel.MAIN;
    private BuilderWire.View view;
    private BuilderWire.Networks networks;

    public BuilderScreen(BuilderMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 300;
        imageHeight = 224;
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(BuilderRegistration.MENU.get(), BuilderScreen::new));
    }

    public static void accept(BuilderWire.View view) {
        if (Minecraft.getInstance().screen instanceof BuilderScreen screen && screen.menu.containerId == view.menu()) screen.view = view;
    }

    public static void accept(BuilderWire.Networks networks) {
        if (Minecraft.getInstance().screen instanceof BuilderScreen screen && screen.menu.containerId == networks.menu()) screen.networks = networks;
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        int x = mouseX - leftPos, y = mouseY - topPos;
        frame(g);
        icon(g, 4, 4, 10, 7, true);
        draw(g, switch (panel) { case MAIN -> title; case FORMS -> text("forms.title"); case NETWORKS -> text("me.title"); }, 30, 11, 181, INK);
        if (view == null) draw(g, text("connecting"), 12, 38, 272, SOFT);
        else switch (panel) {
            case MAIN -> main(g, x, y);
            case FORMS -> gallery(g, x, y);
            case NETWORKS -> networkList(g, x, y);
        }
        g.pose().popPose();
    }

    private void main(GuiGraphics g, int x, int y) {
        boolean busy = busy();
        button(g, 213, 7, 77, 18, text("me.title"), !busy, x, y);
        draw(g, view.source(), 11, 29, 278, SOFT);
        well(g, 10, 41, 290, 63, 0xff33424e);
        int fill = view.progress() * 276 / 100;
        if (fill != 0) g.fill(12, 43, 12 + fill, 61, 0xff326882);
        var bar = font.split(view.status(), 268);
        for (int i = 0; i < Math.min(bar.size(), 2); i++) g.drawString(font, bar.get(i), 15, bar.size() == 1 ? 48 : 43 + i * 9, 0xfff3f8ff, false);
        button(g, 10, MAIN_Y, 98, 18, view.form() == 0 ? text("forms.title") : formName(view.form()), !busy, x, y);
        button(g, 111, MAIN_Y, 18, 18, Component.literal("−"), !busy && view.tempo() > 25, x, y);
        well(g, 130, MAIN_Y, 191, MAIN_Y + 18, 0xff33424e);
        g.drawCenteredString(font, text("tempo", view.tempo()), 160, MAIN_Y + 5, 0xffe9f4fa);
        button(g, 192, MAIN_Y, 18, 18, Component.literal("+"), !busy && view.tempo() < 400, x, y);
        iconButton(g, 212, MAIN_Y, 4, 2, !busy, x, y);
        iconButton(g, 232, MAIN_Y, 6, 0, !busy, x, y);
        iconButton(g, 252, MAIN_Y, 7, 5, canPreview(), x, y);
        iconButton(g, 272, MAIN_Y, 6, 4, !busy && view.recover() > 0, x, y);
        boolean missing = !view.rows().isEmpty() && view.rows().get(0).button() < 0;
        draw(g, missing ? text("list.missing") : text("list.targets", view.totalTargets()), 12, 89, 189, SOFT);
        if (canPlay()) button(g,204,86,86,13,com.gtl.enhancedcore.common.builddesk.DeskPage.tr("restock"),true,x,y);
        well(g, 10, 99, 290, 189, 0xffe0e7eb);
        int hovered = rowAt(x, y, false, view.rows().size());
        for (int i = 0; i < view.rows().size(); i++) {
            var row = view.rows().get(i);
            int yy = LIST_Y + i * LIST_PITCH;
            row(g, yy, LIST_PITCH - 1, i, row.selected(), !busy && row.button() >= 0 && hovered == i);
            int right = Math.min(100, font.width(row.detail()));
            draw(g, row.label(), 17, yy + 4, 262 - right, INK);
            draw(g, row.detail(), 283 - right, yy + 4, right, missing ? 0xff834528 : SOFT);
        }
        if (view.rows().isEmpty()) draw(g, text(view.phase() == Phase.SCAN ? "scanning" : view.phase() == Phase.SELECT ? "empty_scan" : "no_rows"), 17, 112, 266, SOFT);
        button(g, 10, FOOT, 70, 18, text("scan"), !busy, x, y);
        button(g, 84, FOOT, 60, 18, text("play"), canPlay(), x, y);
        button(g, 148, FOOT, 46, 18, text("cancel"), canCancel(), x, y);
        pages(g, x, y, view.page(), view.pages());
    }

    private static Component formName(int choice) { return choice == 0 ? text("form.auto") : text(formKey(choice)); }
    private static String formKey(int choice) { return "form." + FORMS[choice - 1].name().toLowerCase(Locale.ROOT); }
    private static int cardX(int i) { return 10 + i % 3 * 94; }
    private static int cardY(int i) { return 40 + i / 3 * 37; }
    private static int cardAt(int x, int y) {
        for (int i = 0; i < FORMS.length; i++) if (within(x, y, cardX(i), cardY(i), 92, 34)) return i + 1;
        return 0;
    }

    /** Rows have a one-pixel gutter. Hover, tooltip and actions must all exclude that pixel. */
    private static int rowAt(int x, int y, boolean network, int count) {
        int top = network ? NET_Y : LIST_Y;
        int pitch = network ? NET_PITCH : LIST_PITCH;
        if (!within(x, y, 12, top, 276, count * pitch)) return -1;
        int offset = y - top;
        return offset % pitch == pitch - 1 ? -1 : offset / pitch;
    }

    private void gallery(GuiGraphics g, int x, int y) {
        draw(g, text("forms.current", formName(view.form())), 12, 27, 274, SOFT);
        for (int i = 0; i < FORMS.length; i++) {
            int xx = cardX(i), yy = cardY(i);
            boolean selected = view.form() == i + 1, hovered = !busy() && within(x, y, xx, yy, 92, 34);
            well(g, xx, yy, xx+92, yy+34, selected ? 0xffabd2e3 : hovered ? 0xffd5e9ef : 0xffe3eaee);
            g.fill(xx+3, yy+3, xx+38, yy+31, 0xff253546);
            g.blit(ATLAS, xx+5, yy+5, 32, 24, (float)(i % 3 * 64), (float)(i / 3 * 48), 64, 48, 192, 192);
            if (selected) g.fill(xx+1, yy+1, xx+3, yy+33, ACCENT);
            var name = font.split(formName(i + 1), 49);
            int base = yy + (name.size() > 1 ? 7 : 12);
            for (int j = 0; j < Math.min(2, name.size()); j++) g.drawString(font, name.get(j), xx+40, base+j*10, INK, false);
        }
        button(g, 10, FOOT, 124, 18, text("form.auto"), !busy(), x, y);
        button(g, 222, FOOT, 68, 18, text("back"), true, x, y);
    }

    private void networkList(GuiGraphics g, int x, int y) {
        button(g, 222, 7, 68, 18, text("back"), true, x, y);
        draw(g, networks == null ? text("connecting") : text("me.current", networks.selection()), 12, 30, 276, SOFT);
        well(g, 10, NET_Y-2, 290, 190, 0xffe0e7eb);
        if (networks == null) return;
        if (networks.entries().isEmpty()) g.drawWordWrap(font, text("me.empty"), 17, 65, 260, SOFT);
        boolean editable = !busy();
        int hovered = rowAt(x, y, true, networks.entries().size());
        for (int i = 0; i < networks.entries().size(); i++) {
            var net = networks.entries().get(i);
            int yy = NET_Y + i * NET_PITCH;
            row(g, yy, NET_PITCH - 1, i, net.id().equals(networks.bound()), editable && hovered == i);
            draw(g, Component.literal(net.name()), 17, yy+4, 205, INK);
            draw(g, Component.literal(net.location()), 17, yy+15, 266, SOFT);
            var state = text(net.online() ? "me.online" : "me.offline");
            draw(g, state, 283-font.width(state), yy+4, 60, net.online() ? 0xff1b6849 : SOFT);
        }
        button(g, 10, FOOT, 97, 18, text("me.clear"), editable && networks.bound() != null, x, y);
        button(g, 111, FOOT, 75, 18, text("me.refresh"), editable, x, y);
        pages(g, x, y, networks.page(), networks.pages());
    }

    private static void row(GuiGraphics g, int y, int height, int i, boolean selected, boolean hover) {
        g.fill(12, y, 288, y+height, selected ? 0xffabd2e3 : hover ? 0xffc9e6ee : (i%2 == 0 ? 0xffecf0f3 : 0xffe1e8ee));
        if (selected) g.fill(12, y, 14, y+height, ACCENT);
    }
    private void pages(GuiGraphics g, int x, int y, int page, int pages) {
        if (pages <= 1) return;
        boolean enabled = panel != Panel.NETWORKS || !busy();
        iconButton(g, 198, FOOT, 3, 3, enabled && page > 0, x, y);
        iconButton(g, 272, FOOT, 2, 3, enabled && page + 1 < pages, x, y);
        g.drawCenteredString(font, text("pages", page + 1, pages), 244, FOOT+5, INK);
    }

    private boolean busy() {
        return switch (view.phase()) { case SCAN, PLAN, SUMMON, ARRAY, SEND -> true; default -> false; };
    }
    private boolean canPlay() { return view.phase() == Phase.READY; }
    private boolean canPreview() { return canPlay() || view.preview(); }
    private boolean canCancel() { return busy() || view.preview(); }

    @Override public void render(GuiGraphics g, int x, int y, float partial) {
        renderBackground(g);
        super.render(g, x, y, partial);
        if (view == null) return;
        int xx = x - leftPos, yy = y - topPos;
        if (panel == Panel.FORMS) {
            int i = cardAt(xx, yy);
            if (i != 0) g.renderComponentTooltip(font, List.of(formName(i), text(formKey(i)+".tip")), x, y);
            else if (within(xx, yy, 10, FOOT, 124, 18)) g.renderTooltip(font, text("forms.auto_tip"), x, y);
            return;
        }
        if (panel == Panel.NETWORKS) {
            if (networks == null) return;
            int index = rowAt(xx, yy, true, networks.entries().size());
            if (index >= 0) {
                var n = networks.entries().get(index);
                g.renderComponentTooltip(font, List.of(Component.literal(n.name()), Component.literal(n.location()),
                        busy() ? view.status() : text(n.online() ? "me.pick_online" : "me.pick_offline")), x, y);
            } else if (within(xx, yy, 12, 27, 276, 15)) g.renderTooltip(font, text("me.current", networks.selection()), x, y);
            return;
        }
        Component tip = null;
        if (within(xx, yy, 213, 7, 77, 18)) tip = text("me.tip");
        else if (within(xx, yy, 10, 26, 280, 14)) tip = view.source();
        else if (within(xx, yy, 10, MAIN_Y, 98, 18)) tip = text("forms.current", formName(view.form()));
        else if (within(xx, yy, 212, MAIN_Y, 18, 18)) tip = text("bind_tip");
        else if (within(xx, yy, 232, MAIN_Y, 18, 18)) tip = text("unbind_tip");
        else if (within(xx, yy, 252, MAIN_Y, 18, 18)) tip = text(view.preview() ? "preview_off" : "preview_on");
        else if (within(xx, yy, 272, MAIN_Y, 18, 18)) tip = text("recover", view.recover());
        else if (within(xx, yy, 111, MAIN_Y, 99, 18)) tip = text("tempo_tip");
        else if (within(xx, yy, 10, 41, 280, 22)) tip = view.status();
        else {
            int index = rowAt(xx, yy, false, view.rows().size());
            if (index < 0) return;
            var r = view.rows().get(index);
            g.renderComponentTooltip(font, List.of(r.label(), r.detail()), x, y);
            return;
        }
        if (tip != null) g.renderTooltip(font, tip, x, y);
    }

    @Override protected void renderLabels(GuiGraphics g, int x, int y) {}

    private void send(int button) { minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button); }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button != 0 || view == null) return super.mouseClicked(x, y, button);
        int xx = (int) Math.floor(x - leftPos), yy = (int) Math.floor(y - topPos);
        if (panel == Panel.FORMS) {
            int i = cardAt(xx, yy);
            if (within(xx, yy, 222, FOOT, 68, 18)) panel = Panel.MAIN;
            else if (!busy() && (i != 0 || within(xx, yy, 10, FOOT, 124, 18))) { send(FORM_BASE + i); panel = Panel.MAIN; }
            return true;
        }
        if (panel == Panel.NETWORKS) {
            if (within(xx, yy, 222, 7, 68, 18)) panel = Panel.MAIN;
            else if (networks != null && !busy()) {
                int row = rowAt(xx, yy, true, networks.entries().size());
                if (row >= 0)
                    BuilderWire.bindNetwork(menu.containerId, networks.entries().get(row).id());
                else if (within(xx, yy, 10, FOOT, 97, 18) && networks.bound() != null) send(ME_CLEAR);
                else if (within(xx, yy, 111, FOOT, 75, 18)) send(ME_REFRESH);
                else pageClick(xx, yy, networks.page(), networks.pages(), ME_PREV, ME_NEXT);
            }
            return true;
        }
        if (canPlay() && within(xx, yy, 204, 86, 86, 13)) { send(RESTOCK); return true; }
        if (!busy() && within(xx, yy, 10, MAIN_Y, 98, 18)) { panel = Panel.FORMS; return true; }
        if (!busy() && within(xx, yy, 213, 7, 77, 18)) { panel = Panel.NETWORKS; networks = null; send(ME_OPEN); return true; }
        int action = -1;
        if (within(xx, yy, 111, MAIN_Y, 18, 18) && !busy() && view.tempo() > 25) action = FASTER;
        else if (within(xx, yy, 192, MAIN_Y, 18, 18) && !busy() && view.tempo() < 400) action = SLOWER;
        else if (within(xx, yy, 212, MAIN_Y, 18, 18) && !busy()) action = BIND;
        else if (within(xx, yy, 232, MAIN_Y, 18, 18) && !busy()) action = UNBIND;
        else if (within(xx, yy, 252, MAIN_Y, 18, 18) && canPreview()) action = PREVIEW;
        else if (within(xx, yy, 272, MAIN_Y, 18, 18) && !busy() && view.recover() > 0) action = COLLECT;
        else if (within(xx, yy, 10, FOOT, 70, 18) && !busy()) action = SCAN;
        else if (within(xx, yy, 84, FOOT, 60, 18) && canPlay()) action = RUN;
        else if (within(xx, yy, 148, FOOT, 46, 18) && canCancel()) action = CANCEL;
        else if (pageClick(xx, yy, view.page(), view.pages(), PREV, NEXT)) return true;
        else if (!busy()) {
            int row = rowAt(xx, yy, false, view.rows().size());
            if (row >= 0) action = view.rows().get(row).button();
        }
        if (action < 0) return super.mouseClicked(x, y, button);
        send(action); return true;
    }

    private boolean pageClick(int x, int y, int page, int pages, int prev, int next) {
        int step = pageStep(x, y, page, pages);
        if (step == 0) return false;
        send(step < 0 ? prev : next);
        return true;
    }

    private static int pageStep(int x, int y, int page, int pages) {
        if (page > 0 && within(x, y, 198, FOOT, 18, 18)) return -1;
        if (page + 1 < pages && within(x, y, 272, FOOT, 18, 18)) return 1;
        return 0;
    }

    @Override public boolean mouseScrolled(double x, double y, double scroll) {
        if (view != null && panel != Panel.FORMS && within((int)(x-leftPos),(int)(y-topPos),10,panel == Panel.MAIN ? LIST_Y : NET_Y,280,panel == Panel.MAIN ? 85 : 140)) {
            boolean net = panel == Panel.NETWORKS;
            if (net && (networks == null || busy())) return true;
            int page = net ? networks.page() : view.page(), pages = net ? networks.pages() : view.pages();
            if (scroll > 0 && page > 0) send(net ? ME_PREV : PREV);
            if (scroll < 0 && page+1 < pages) send(net ? ME_NEXT : NEXT);
            return true;
        }
        return super.mouseScrolled(x, y, scroll);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && panel != Panel.MAIN) { panel = Panel.MAIN; return true; }
        return super.keyPressed(key, scan, modifiers);
    }

    private void frame(GuiGraphics g) {
        g.fill(2, 2, 298, 222, PANEL);
        g.fill(2, 2, 298, 4, PAPER);
        g.fill(2, 220, 298, 222, EDGE);
        g.fill(2, 4, 4, 220, PAPER);
        g.fill(296, 4, 298, 220, EDGE);
        g.blit(TERMINAL, 0, 0, 0, 0, 6, 6);
        g.blit(TERMINAL, 294, 0, 188, 0, 6, 6);
        g.blit(TERMINAL, 0, 218, 0, 161, 6, 6);
        g.blit(TERMINAL, 294, 218, 169, 161, 6, 6);
    }

    private static void well(GuiGraphics g, int x, int y, int x2, int y2, int color) {
        g.fill(x, y, x2, y2, EDGE);
        g.fill(x + 1, y + 1, x2, y2, PAPER);
        g.fill(x + 1, y + 1, x2 - 1, y2 - 1, color);
    }

    private void button(GuiGraphics g, int x, int y, int width, int height, Component text, boolean enabled, int mouseX, int mouseY) {
        g.fill(x, y, x + width, y + height, EDGE);
        g.fill(x, y, x + width - 1, y + height - 1, PAPER);
        g.fill(x + 1, y + 1, x + width - 1, y + height - 1,
                enabled && within(mouseX, mouseY, x, y, width, height) ? 0xffd7eef5 : enabled ? 0xffd1d6d9 : PANEL);
        int textWidth = Math.min(font.width(text), width - 8);
        draw(g, text, x + (width - textWidth) / 2, y + 5, textWidth, enabled ? INK : 0xff798088);
    }

    private void iconButton(GuiGraphics g, int x, int y, int col, int row, boolean enabled, int mouseX, int mouseY) {
        button(g, x, y, 18, 18, Component.empty(), enabled, mouseX, mouseY);
        icon(g, col, row, x + 1, y + 1, enabled);
    }

    private static void icon(GuiGraphics g, int col, int row, int x, int y, boolean enabled) {
        if (!enabled) g.setColor(.55f, .55f, .55f, 1);
        g.blit(STATES, x, y, (float) (col * 16), (float) (row * 16), 16, 16, 256, 256);
        if (!enabled) g.setColor(1, 1, 1, 1);
    }

    private void draw(GuiGraphics g, Component text, int x, int y, int width, int color) {
        if (width <= 0) return;
        FormattedCharSequence shown = font.width(text) <= width ? text.getVisualOrderText()
                : Component.literal(font.plainSubstrByWidth(text.getString(), Math.max(0, width - font.width("…"))) + "…").getVisualOrderText();
        g.drawString(font, shown, x, y, color, false);
    }

    private static boolean within(int x, int y, int x0, int y0, int w, int h) { return x >= x0 && x < x0 + w && y >= y0 && y < y0 + h; }
}
