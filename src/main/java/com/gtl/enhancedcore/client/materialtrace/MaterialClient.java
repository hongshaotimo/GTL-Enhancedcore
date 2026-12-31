package com.gtl.enhancedcore.client.materialtrace;

import appeng.api.stacks.*;
import appeng.client.gui.*;
import appeng.client.gui.me.common.*;
import appeng.client.gui.widgets.IconButton;
import appeng.menu.me.crafting.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.ordertrace.*;
import com.gtl.enhancedcore.common.materialtrace.*;
import com.gtl.enhancedcore.common.ordertrace.*;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.settings.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class MaterialClient {
    public interface Monitor { AEKey material$row(int y); boolean material$icon(int y); boolean material$frozen(); }
    interface Focus { List<AEKey> keys(Screen screen, int x, int y); }
    static Focus jei;
    static final KeyMapping KEY = new KeyMapping("gtl_enhancedcore.material_trace.key", KeyConflictContext.GUI,
            KeyModifier.NONE, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "key.categories.gtl_enhancedcore");
    @Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Keys {
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) { event.register(KEY); }
    }
    private static MaterialView page;
    private static MaterialPanel panel;
    private static AbstractContainerMenu origin;
    private static Screen picking;
    private static long sequence, expecting, lastSent, heartbeat;
    private static final ArrayDeque<Long> retired = new ArrayDeque<>();
    private static void retire() {
        if (page == null || page.session() == 0) return;
        if (retired.size() == 16) retired.removeFirst();
        retired.addLast(page.session());
    }
    private static boolean blockRelease, down, drawing, frozen;
    private static AEKey pending;
    private static Return returning;
    private record Return(Class<?> type, AEKey key, long generation, long until, MaterialPanel panel, boolean frozen) {}
    private MaterialClient() {}
    public static boolean active() { return panel != null; }
    public static Component hint() {
        return (KEY.isUnbound() ? tr("unbound") : tr("hint", KEY.getTranslatedKeyMessage())).withStyle(ChatFormatting.AQUA);
    }
    public static IconButton button(Screen host) {
        return new IconButton(b -> {
            if (active()) { back(); return; }
            if (pending != null && !Screen.hasShiftDown()) { begin(pending); return; }
            pending = null;
            picking = picking == host ? null : host;
        }) {
            @Override protected Icon getIcon() { return picking == host ? Icon.ARROW_LEFT : Icon.LEVEL_ITEM; }
            @Override public List<Component> getTooltipMessage() {
                return List.of(tr("key"), hint(), pending == null ? tr("pick") : tr("continue", pending.getDisplayName()));
            }
        };
    }
    private static AbstractContainerMenu menu() {
        var player = Minecraft.getInstance().player;
        return player == null ? null : player.containerMenu;
    }
    private static Component notice;
    private static java.lang.ref.WeakReference<Screen> noticeHost;
    private static long noticeUntil;
    private static void say(Component text) {
        var mc = Minecraft.getInstance();
        if (mc.screen == null) {
            if (mc.player != null) mc.player.displayClientMessage(text, true);
            return;
        }
        // A container hides vanilla's action bar. Put the same transient hint above its lower edge.
        noticeHost = new java.lang.ref.WeakReference<>(mc.screen);
        noticeUntil = System.nanoTime() + 3_000_000_000L;
        notice = text;
    }
    public static boolean order(AEKey key, TraceView order, long ref) {
        if (order == null || key == null || menu() == null || menu().containerId != order.menu()) return false;
        return query(key, order.session(), order.revision(), ref);
    }
    static void begin(AEKey key) {
        var v = TraceClient.previous();
        if (v != null && menu() != null && v.menu() == menu().containerId) order(key, v, 0);
        else query(key, 0, 0, 0);
    }
    private static boolean query(AEKey key, long trace, long revision, long ref) {
        var m = menu();
        if (m == null || !(key instanceof AEItemKey || key instanceof AEFluidKey)) return false;
        picking = null;
        pending = key;
        notice = null;
        origin = m;
        frozen = Minecraft.getInstance().screen instanceof Monitor monitor && monitor.material$frozen();
        expecting = ++sequence;
        lastSent = System.nanoTime();
        if (!MaterialNetwork.request(new Request(m.containerId, 0, 0, expecting, Op.OPEN, 0, 0, trace, revision, ref, key))) {
            pending = null;
            clear();
            say(tr("large"));
            return false;
        }
        return true;
    }
    private static boolean focus(Screen screen, int x, int y) {
        if (screen instanceof TracePanel.Host host && host.trace$panel().materialAt(x,y)) return true;
        AEKey key = null;
        if (screen instanceof MEStorageScreen<?> storage && storage.getSlotUnderMouse() instanceof RepoSlot slot) {
            var entry = slot.getEntry();
            if (entry != null && entry.isMeaningful()) key = entry.getWhat();
        } else if (screen instanceof Monitor monitor && screen instanceof AEBaseScreen<?> ae
                && x >= ae.getGuiLeft() + 27 && x < ae.getGuiLeft() + ae.getXSize() - 17) {
            key = monitor.material$row(y - ae.getGuiTop());
        }
        if (key != null) { begin(key); return true; }
        if (jei == null) return false;
        var choices = jei.keys(screen, x, y);
        if (choices.isEmpty()) return false;
        if (choices.size() == 1) begin(choices.getFirst());
        else {
            origin = menu();
            panel = new MaterialPanel(choices);
        }
        return true;
    }
    public static void update(MaterialView view) {
        var m = menu();
        if (m == null || m.containerId != view.menu() || retired.contains(view.session())) return;
        if (view.data().key() == null && view.session() != 0 && (page == null || view.session() != page.session())) return;
        if (view.sequence() == 0 && (page == null || view.session() != page.session())) {
            if (view.revision() != 1 || view.session() == 0) return;
            retire();
            origin = m;
            page = null;
            expecting = 0;
        } else {
            if (view.sequence() < expecting || page != null && view.sequence() < page.sequence()) return;
            if (view.session() == 0 && view.sequence() != expecting) return;
            if (page != null && view.session() == page.session() && view.revision() <= page.revision()) return;
            if ((page == null || page.session() != view.session()) && view.sequence() != expecting) return;
            if (m != origin && view.sequence() != expecting) return;
        }
        if (view.data().key() == null) {
            if (!view.data().headline().equals(tr("select_hint"))) pending = null;
            if (!view.data().headline().equals(tr("closed"))) say(view.data().headline());
            clear();
            return;
        }
        origin = m;
        expecting = 0;
        pending = null;
        // Live pushes only acknowledge a revision. They do not renew the server-side lease.
        if (page == null || page.session() != view.session()) heartbeat = System.nanoTime();
        if (returning != null && view.sequence() == 0 && m.getClass() == returning.type
                && returning.key.equals(view.data().key()) && returning.generation == view.data().generation()) {
            panel = returning.panel;
            frozen = returning.frozen;
            returning = null;
        } else if (panel == null || page == null || page.session() != view.session()) panel = new MaterialPanel(List.of());
        page = view;
        panel.update(view, frozen);
    }
    static void send(Op op, long value, int option) {
        if (page == null || origin == null || origin != menu() || expecting != 0 && op != Op.CLOSE) return;
        long seq = ++sequence;
        if (op != Op.KEEP) {
            expecting = seq;
            lastSent = System.nanoTime();
        }
        MaterialNetwork.request(new Request(origin.containerId, page.session(), page.revision(), seq, op, value, option, 0, 0, 0, null));
    }
    public static void remote(TraceNetwork.Response response) {
        if (page == null || response.menu() != page.menu() || origin == null) return;
        returning = new Return(origin.getClass(), page.data().key(), page.data().generation(),
                System.nanoTime() + 600_000_000_000L, panel, frozen);
        clear();
    }
    private static void clear() { retire(); page = null; panel = null; origin = null; expecting = 0; picking = null; frozen = false; }
    static void back() {
        if (page == null) clear();
        else send(Op.BACK, 0, 0);
    }
    static void choose(AEKey value) { clear(); begin(value); }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(); retired.clear(); sequence = 0; pending = null; returning = null; down = false; blockRelease = false;
        notice = null;
        noticeHost = null;
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var m = menu();
        var screen = Minecraft.getInstance().screen;
        if (picking != null && screen != picking) picking = null;
        long now = System.nanoTime();
        if (notice != null && (noticeHost.get() != screen || now >= noticeUntil)) notice = null;
        if (returning != null && (now >= returning.until || m == null)) returning = null;
        if (origin == null) return;
        if (menu() != origin && (expecting == 0 || now - lastSent > 2_000_000_000L)) { clear(); return; }
        if (expecting != 0 && now - lastSent > 5_000_000_000L) { say(tr("expired")); clear(); return; }
        if (!active()) return;
        if (screen == null) {
            if (page != null && menu() == origin && m == Minecraft.getInstance().player.inventoryMenu)
                Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(Minecraft.getInstance().player));
            else { send(Op.CLOSE, 0, 0); clear(); }
            return;
        }
        if (page != null && expecting == 0 && now - heartbeat >= 5_000_000_000L) {
            send(Op.KEEP, 0, 0);
            heartbeat = now;
        }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void key(ScreenEvent.KeyPressed.Pre e) {
        int key = e.getKeyCode();
        if (active()) {
            if (key == GLFW.GLFW_KEY_ESCAPE) back();
            else panel.key(key, e.getScanCode(), e.getModifiers());
            e.setCanceled(true);
            return;
        }
        if (picking != null && key == GLFW.GLFW_KEY_ESCAPE) { picking = null; e.setCanceled(true); return; }
        if (!KEY.isActiveAndMatches(InputConstants.getKey(key, e.getScanCode()))) return;
        if (e.getScreen().getFocused() instanceof EditBox text && text.isFocused() && KEY.getKeyModifier() == KeyModifier.NONE
                && (key >= GLFW.GLFW_KEY_SPACE && key <= GLFW.GLFW_KEY_GRAVE_ACCENT
                || key >= GLFW.GLFW_KEY_KP_0 && key <= GLFW.GLFW_KEY_KP_EQUAL)) return;
        if (down || expecting != 0) { e.setCanceled(true); return; }
        var mc = Minecraft.getInstance();
        int x = (int)(mc.mouseHandler.xpos() * e.getScreen().width / mc.getWindow().getScreenWidth());
        int y = (int)(mc.mouseHandler.ypos() * e.getScreen().height / mc.getWindow().getScreenHeight());
        if (focus(e.getScreen(), x, y)) { down = true; e.setCanceled(true); }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void release(ScreenEvent.KeyReleased.Pre e) {
        if (KEY.matches(e.getKeyCode(), e.getScanCode())) down = false;
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void character(ScreenEvent.CharacterTyped.Pre e) {
        if (active()) { panel.character(e.getCodePoint(), e.getModifiers()); e.setCanceled(true); }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void press(ScreenEvent.MouseButtonPressed.Pre e) {
        blockRelease = false;
        if (active()) {
            if (e.getButton() == 0) panel.click((int)e.getMouseX(), (int)e.getMouseY());
            else if (e.getButton() == 1) back();
        } else {
            var host = e.getScreen();
            boolean monitor = host instanceof Monitor && host instanceof AEBaseScreen<?> ae
                    && e.getButton() == 0 && e.getMouseX() >= ae.getGuiLeft() + 29 && e.getMouseX() < ae.getGuiLeft() + 45
                    && ((Monitor)host).material$icon((int)e.getMouseY() - ae.getGuiTop())
                    && (!Screen.hasShiftDown() || ((Monitor)host).material$frozen())
                    && !Screen.hasControlDown() && !Screen.hasAltDown();
            boolean hotkey = KEY.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(e.getButton()));
            if (!monitor && !hotkey && !(picking == host && e.getButton() == 0)) return;
            if (!focus(host, (int)e.getMouseX(), (int)e.getMouseY())) return;
        }
        blockRelease = true;
        e.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void up(ScreenEvent.MouseButtonReleased.Pre e) {
        if (active()) panel.up((int)e.getMouseX(), (int)e.getMouseY());
        if (active() || blockRelease) { blockRelease = false; e.setCanceled(true); }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void drag(ScreenEvent.MouseDragged.Pre e) {
        if (active()) { panel.drag((int)e.getMouseX(), (int)e.getMouseY()); e.setCanceled(true); }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void scroll(ScreenEvent.MouseScrolled.Pre e) {
        if (active()) { panel.scroll(e.getScrollDelta() > 0 ? -1 : 1); e.setCanceled(true); }
    }
    @SubscribeEvent public static void monitorHint(RenderTooltipEvent.GatherComponents e) {
        var mc = Minecraft.getInstance();
        if (active() || !(mc.screen instanceof Monitor monitor) || !(mc.screen instanceof AEBaseScreen<?> ae)) return;
        int x = (int)(mc.mouseHandler.xpos() * ae.width / mc.getWindow().getScreenWidth()) - ae.getGuiLeft();
        int y = (int)(mc.mouseHandler.ypos() * ae.height / mc.getWindow().getScreenHeight()) - ae.getGuiTop();
        if (x >= 29 && x < 45 && monitor.material$icon(y))
            e.getTooltipElements().add(com.mojang.datafixers.util.Either.left(tr("click_monitor").withStyle(ChatFormatting.AQUA)));
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void tooltip(RenderTooltipEvent.Pre e) {
        if (active() && !drawing) e.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public static void draw(ScreenEvent.Render.Post e) {
        if (!active()) {
            if (notice != null && noticeHost.get() == e.getScreen()) {
                var font = Minecraft.getInstance().font;
                int x = Math.max(4, (e.getScreen().width - font.width(notice)) / 2 - 12);
                e.getGuiGraphics().renderTooltip(font, notice, x, e.getScreen().height - 13);
            }
            return;
        }
        if (menu() != origin) return;
        drawing = true;
        try { panel.draw(e.getScreen(), e.getGuiGraphics(), e.getMouseX(), e.getMouseY()); }
        finally { drawing = false; }
    }
}
