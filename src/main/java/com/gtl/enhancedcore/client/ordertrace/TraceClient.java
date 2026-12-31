package com.gtl.enhancedcore.client.ordertrace;

import static com.gtl.enhancedcore.common.ordertrace.TraceView.*;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.ordertrace.*;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.integration.ae2.widget.AEPatternViewExtendSlotWidget;
import org.gtlcore.gtlcore.client.ae2.graph.GraphPlanningErrorScreen;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class TraceClient {
    private TraceClient() {}
    private static TracePanel.Saved saved;
    private static TraceNetwork.Response opening;
    private static AbstractContainerMenu remote;
    private static appeng.menu.slot.AppEngSlot highlighted;
    private static int providerPage = -1;
    private static AbstractContainerMenu origin;
    private static TraceView snapshot;
    private static long since;
    private static boolean consumed, returning;

    public static void notice() {
        var player = Minecraft.getInstance().player;
        if (player != null && panel() == null && opening == null && appeng.core.AEConfig.instance().isNotifyForFinishedCraftingJobs())
            player.displayClientMessage(text("notice"), true);
    }

    private static TracePanel panel() {
        return Minecraft.getInstance().screen instanceof TracePanel.Host host ? host.trace$panel() : null;
    }
    public static TraceView previous() {
        var player = Minecraft.getInstance().player;
        return player != null && player.containerMenu == origin ? snapshot : null;
    }
    public static void update(TraceView view) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.containerMenu.containerId != view.menu()) return;
        var prev = previous();
        if (prev != null && (prev.session() > view.session()
                || prev.session() == view.session() && prev.revision() >= view.revision())) return;
        origin = mc.player.containerMenu;
        snapshot = view;
        var panel = panel();
        if (mc.screen instanceof GraphPlanningErrorScreen error && error.getParent() instanceof TracePanel.Host host)
            panel = host.trace$panel();
        if (panel == null) return;
        panel.accept(view);
        if (saved != null && returning && !view.order().equals(NONE)) {
            panel.resume(saved);
            clear();
        }
    }
    public static void reply(TraceNetwork.Response response) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.containerMenu.containerId != response.menu()) return;
        var panel = panel();
        if (panel != null && !panel.matches(response.session())) return;
        if (response.error() != null) {
            if (panel != null) { panel.message(response.error()); clear(); }
            else {
                mc.player.displayClientMessage(response.error(), true);
                returning = false;
            }
        } else if (panel != null || MaterialClient.active()) {
            saved = panel == null ? null : panel.save();
            MaterialClient.remote(response);
            opening = response;
            remote = null;
            highlighted = null;
            providerPage = -1;
            returning = false;
            since = System.nanoTime();
        }
    }
    public static void prepareSource(MetaMachine holder) {
        if (opening != null && opening.slot() >= 0 && remote == null && System.nanoTime() - since < 3_000_000_000L
                && holder instanceof MEPatternBufferPartMachine buffer)
            TracePages.prepare(buffer.getPatternInventory(), opening.slot());
    }
    private static void clear() {
        opening = null; remote = null; saved = null; returning = false;
        highlighted = null;
        providerPage = -1;
        TracePages.clear();
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(); origin = null; snapshot = null;
    }
    @SubscribeEvent public static void tick(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        var player = Minecraft.getInstance().player;
        if (origin != null && (player == null || player.containerMenu != origin)) { origin = null; snapshot = null; }
        if (snapshot != null && panel() != null) panel().accept(snapshot);
        if (opening == null) return;
        if (player == null || player.containerMenu == player.inventoryMenu
                || !returning && remote != null && player.containerMenu != remote
                || (returning || remote == null) && System.nanoTime() - since > 15_000_000_000L) clear();
    }
    // Both GTLCore and ExtendedAE Plus paginate the same set of 36-slot pages, but neither
    // exposes a shared page setter. The two injected fields only affect the local screen.
    // Initialise them once, then let the player's own buttons control the page.
    private static boolean setPage(Class<?> owner, Object screen, String fieldName, int page) {
        try {
            var field = owner.getDeclaredField(fieldName);
            if (field.getType() != int.class || !field.trySetAccessible()) return false;
            field.setInt(screen, page);
            return true;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return false;
        }
    }
    @SubscribeEvent public static void focus(ScreenEvent.Render.Pre event) {
        if (opening == null || returning || remote != null || opening.slot() < 0 || System.nanoTime() - since > 5_000_000_000L
                || !(event.getScreen() instanceof appeng.client.gui.AEBaseScreen<?> screen)
                || screen.getMenu().containerId == opening.menu()
                || !(screen.getMenu().getTarget() instanceof appeng.helpers.patternprovider.PatternProviderLogicHost host)) return;
        remote = screen.getMenu();
        var slots = screen.getMenu().getSlots(appeng.menu.SlotSemantics.ENCODED_PATTERN);
        for (int i = 0; i < slots.size(); i++) {
            if (!(slots.get(i) instanceof appeng.menu.slot.AppEngSlot slot)
                    || slot.getInventory() != host.getLogic().getPatternInv() || slot.getSlotIndex() != opening.slot()) continue;
            highlighted = slot;
            if (!screen.getClass().getName().equals("com.glodblock.github.extendedae.client.gui.GuiExPatternProvider")) return;
            providerPage = i / 36;
            if (providerPage > 0) {
                boolean core = setPage(appeng.client.gui.AEBaseScreen.class, screen, "gtlcore$exPatternProviderPage", providerPage);
                boolean plus = setPage(screen.getClass(), screen, "eap$currentPage", providerPage);
                if (core || plus) {
                    screen.repositionSlots(appeng.menu.SlotSemantics.ENCODED_PATTERN);
                    screen.repositionSlots(appeng.menu.SlotSemantics.STORAGE);
                }
            }
            return;
        }
    }

    @SubscribeEvent public static void render(ScreenEvent.Render.Post event) {
        if (event.getScreen() instanceof GraphPlanningErrorScreen error && error.getParent() instanceof TracePanel.Host host) {
            host.trace$panel().failure(error, event.getGuiGraphics(), event.getMouseX(), event.getMouseY());
            return;
        }
        if (panel() != null) { panel().badge(event.getGuiGraphics()); return; }
        if (opening == null) return;
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen)) return;
        var menu = screen.getMenu();
        if (remote == null && menu.containerId != opening.menu() && System.nanoTime() - since < 5_000_000_000L) remote = menu;
        if (menu != remote || System.nanoTime() - since > 10_000_000_000L || opening.slot() < 0) return;
        var g = event.getGuiGraphics();
        int x = -1, y = -1;
        if (menu instanceof ModularUIContainer ui) {
            for (var widget : ui.getModularUI().getFlatVisibleWidgetCollection()) {
                if (widget instanceof AEPatternViewExtendSlotWidget slot && slot.getHandler().getSlotIndex() == opening.slot()) {
                    x = slot.getPositionX();
                    y = slot.getPositionY();
                    pageLabel(g, slot);
                    break;
                }
            }
        } else if (highlighted != null && screen instanceof appeng.client.gui.AEBaseScreen<?> provider) {
            boolean visible = highlighted.x >= 0 && highlighted.y >= 0 && highlighted.isActive();
            if (visible) {
                x = screen.getGuiLeft() + highlighted.x - 1;
                y = screen.getGuiTop() + highlighted.y - 1;
            }
            providerLabel(g, provider, visible);
        }
        if (x >= 0 && y >= 0) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.renderOutline(x, y, 18, 18, 0xff00a7be);
            g.pose().popPose();
        }
    }

    // Reuse only the gap between the native previous-page control and its page counter.
    private static void pageLabel(GuiGraphics g, AEPatternViewExtendSlotWidget slot) {
        var group = slot.getParent();
        if (group == null || group.getParent() == null) return;
        int bottom = group.getPositionY() + group.getSizeHeight();
        var font = Minecraft.getInstance().font;
        var label = text("slot_number", opening.slot() + 1);
        for (var sibling : group.getParent().widgets) {
            if (!(sibling instanceof LabelWidget counter) || counter.getPositionY() < bottom) continue;
            int left = -1;
            int right = counter.getPositionX() - 5;
            for (var w : group.getParent().widgets) {
                if (w instanceof ButtonWidget && w.getPositionX() < right && w.getPositionY() <= counter.getPositionY()
                        && w.getPositionY() + w.getSizeHeight() > counter.getPositionY())
                    left = Math.max(left, w.getPositionX() + w.getSizeWidth() + 5);
            }
            if (left >= 0 && right - left >= font.width(label)) {
                g.drawString(font, label, (left + right - font.width(label)) / 2, counter.getPositionY(), 0xffffffff, true);
                return;
            }
        }
    }

    private static void providerLabel(GuiGraphics g, appeng.client.gui.AEBaseScreen<?> screen, boolean visible) {
        var heading = screen.getStyle().getText().get("interface_config");
        if (heading == null || heading.getPosition() == null || heading.getPosition().getLeft() == null
                || heading.getPosition().getTop() == null || heading.getText() == null) return;
        var font = Minecraft.getInstance().font;
        var label = providerPage >= 0 && !visible ? text("page_slot", providerPage + 1, opening.slot() + 1)
                : text("slot_number", opening.slot() + 1);
        int margin = heading.getPosition().getLeft();
        int x = screen.getXSize() - margin - font.width(label);
        int y = heading.getPosition().getTop();
        if (providerPage >= 0) {
            // The extended screen already owns the entire patterns header for two page
            // counters and their arrows. Use the empty row below the native title.
            var title = screen.getStyle().getText().get("dialog_title");
            if (title == null || title.getPosition() == null || title.getPosition().getTop() == null) return;
            int top = title.getPosition().getTop();
            if (y - top < 2 * (font.lineHeight + 1) || font.width(label) > screen.getXSize() - 2 * margin) return;
            x = margin;
            y = (top + y) / 2;
        } else if (x <= margin + font.width(heading.getText()) + 6) return;
        x += screen.getGuiLeft();
        y += screen.getGuiTop();
        for (var child : screen.children()) {
            if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget && widget.visible
                    && widget.getX() < x + font.width(label) && widget.getX() + widget.getWidth() > x
                    && widget.getY() < y + font.lineHeight && widget.getY() + widget.getHeight() > y) return;
        }
        int color = screen.getStyle().getColor(appeng.client.gui.style.PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        g.drawString(font, label, x, y, color, false);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void key(ScreenEvent.KeyPressed.Pre e) {
        if (MaterialClient.active() || e.getKeyCode() != GLFW.GLFW_KEY_ESCAPE) return;
        var panel = panel();
        if (panel != null && panel.back()) { e.setCanceled(true); return; }
        var player = Minecraft.getInstance().player;
        if (opening != null && player != null && player.containerMenu == remote && remote != null && remote.getCarried().isEmpty()) {
            if (!returning) {
                returning = true;
                since = System.nanoTime();
                TraceNetwork.request(remote.containerId, opening.session(), opening.lease(), BACK);
                e.setCanceled(true);
            } else clear();
        }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void click(ScreenEvent.MouseButtonPressed.Pre e) {
        consumed = false;
        if (MaterialClient.active() || panel() == null || !(e.getScreen() instanceof AbstractContainerScreen<?> screen)) return;
        if (panel().press((int)e.getMouseX() - screen.getGuiLeft(), (int)e.getMouseY() - screen.getGuiTop(), e.getButton())) {
            consumed = true;
            e.setCanceled(true);
        }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void release(ScreenEvent.MouseButtonReleased.Pre e) {
        if (consumed) { consumed = false; e.setCanceled(true); }
    }
    @SubscribeEvent public static void drag(ScreenEvent.MouseDragged.Post e) { if (panel() != null) panel().scrolled(); }
    @SubscribeEvent public static void pressed(ScreenEvent.MouseButtonPressed.Post e) { if (panel() != null) panel().scrolled(); }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void scroll(ScreenEvent.MouseScrolled.Pre e) {
        if (!MaterialClient.active() && panel() != null && e.getScreen() instanceof AbstractContainerScreen<?> screen && panel().wheel(
                (int)e.getMouseX() - screen.getGuiLeft(), (int)e.getMouseY() - screen.getGuiTop(), e.getScrollDelta()))
            e.setCanceled(true);
    }
}
