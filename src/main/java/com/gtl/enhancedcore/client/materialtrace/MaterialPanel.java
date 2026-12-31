package com.gtl.enhancedcore.client.materialtrace;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.*;
import appeng.client.Point;
import appeng.client.gui.Icon;
import appeng.client.gui.me.items.CraftingTermScreen;
import appeng.client.gui.widgets.Scrollbar;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gtl.enhancedcore.client.ordertrace.TracePanel;
import com.gtl.enhancedcore.client.production.ProductionScreen;
import com.gtl.enhancedcore.common.faulthistory.FaultPanel;
import com.gtl.enhancedcore.common.gui.GuiStyle;
import com.gtl.enhancedcore.common.parallelcheck.ParallelPanel;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIGuiContainer;
import com.gtl.enhancedcore.common.materialtrace.MaterialView;
import java.math.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;
import static com.gtl.enhancedcore.client.materialtrace.MaterialClient.send;

/** A page in the host's work area. Rebuild only on a new page, layout, language or scroll change. */
final class MaterialPanel {
    private static final int BG = 0xffc6c6c6, INK = 0xff383838, SOFT = 0xff525252, LINK = 0xff0d5775;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private boolean modular, meter;
    private int displayTop, displayHeight, hostWidth, hostHeight;
    private Rect2i machineRect;
    private java.lang.ref.WeakReference<Screen> machineHost;
    private final Font font = Minecraft.getInstance().font;
    private final Scrollbar bar = new Scrollbar(Scrollbar.SMALL);
    private final List<AEKey> choices;
    private final List<Cell> cells = new ArrayList<>();
    // The network list and its selected order may both be rendered with the ORDER tab.
    private record Position(Tab tab, boolean scoped, int window) {
        Position(Data d) { this(d.tab(), d.scoped(), d.window()); }
    }
    private final Map<Position,Integer> positions = new HashMap<>();
    private MaterialView view;
    private Data d;
    private Language language;
    private EditBox low, eta;
    private int x, y, w, h, count, visible, first, minutes = 5;
    private boolean dirty = true, scrollable, once, frozen, toEnd, invalid;
    private record Cell(Rect2i area, List<Component> tip, Runnable action, Paint paint) {}
    private interface Paint { void draw(GuiGraphics g, boolean hot); }

    MaterialPanel(List<AEKey> choices) { this.choices = choices; }
    void update(MaterialView next, boolean frozen) {
        var data = next.data();
        boolean newKey = d == null || !d.key().equals(data.key()) || d.generation() != data.generation();
        boolean changed = newKey || d.tab() != data.tab() || d.scoped() != data.scoped() || d.window() != data.window();
        if (changed) {
            if (newKey) positions.clear();
            else positions.put(new Position(d), first);
            first = positions.getOrDefault(new Position(data), 0);
            toEnd = false;
        } else if (data.offset() != d.offset()) { toEnd = data.offset() < d.offset(); first = 0; }
        if (data.tab() == Tab.ALERTS && (changed || d.low() != data.low() || d.eta() != data.eta())) {
            low = entry(tr("low"), data.low(), 19);
            eta = entry(tr("minutes"), data.low() == -1 && data.eta() == -1 ? 10 : data.eta(), 4);
            invalid = false;
        } else if (data.tab() != Tab.ALERTS) low = eta = null;
        view = next; d = data; this.frozen = frozen; dirty = true;
    }
    private EditBox entry(Component label, long n, int max) {
        var box = new EditBox(font, 0, 0, 48, 12, label);
        box.setBordered(false);
        box.setMaxLength(max);
        box.setTextColor(0xffeeeeee);
        box.setFilter(value -> value.chars().allMatch(ch -> ch >= '0' && ch <= '9'));
        box.setValue(n < 0 ? "" : Long.toString(n));
        box.setHint(Component.literal("—"));
        box.setResponder(ignored -> { dirty = true; invalid = false; });
        return box;
    }
    private void save() {
        try {
            long n = low.getValue().isEmpty() ? -1 : Long.parseLong(low.getValue());
            int t = eta.getValue().isEmpty() ? -1 : Integer.parseInt(eta.getValue());
            invalid = t == 0 || t > 1440;
            if (!invalid) send(Op.SAVE, n, t);
        } catch (NumberFormatException overflow) { invalid = true; }
        dirty = true;
    }
    private void edit(EditBox selected) {
        if (low != null) { low.setFocused(low == selected); eta.setFocused(eta == selected); }
    }
    void key(int key, int code, int mods) {
        if (low != null) {
            if (key == GLFW.GLFW_KEY_TAB) { edit(low.isFocused() ? eta : low); return; }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { save(); return; }
            if (low.keyPressed(key, code, mods) || eta.keyPressed(key, code, mods)) return;
        }
        switch (key) {
            case GLFW.GLFW_KEY_UP -> scroll(-1);
            case GLFW.GLFW_KEY_DOWN -> scroll(1);
            case GLFW.GLFW_KEY_PAGE_UP -> scroll(-visible);
            case GLFW.GLFW_KEY_PAGE_DOWN -> scroll(visible);
            case GLFW.GLFW_KEY_BACKSPACE -> { if (low == null) MaterialClient.back(); }
        }
    }
    void character(char ch, int mods) {
        if (low != null) { low.charTyped(ch, mods); eta.charTyped(ch, mods); }
    }
    void click(int mx, int my) {
        if (dirty) return;
        edit(null);
        if (scrollable && bar.getBounds().contains(mx, my)) {
            bar.onMouseDown(new Point(mx, my), 0); move(bar.getCurrentScroll()); return;
        }
        for (var c : cells) if (c.action != null && c.area.contains(mx, my)) {
            c.action.run();
            if (low != null && low.isFocused()) low.mouseClicked(mx, my, 0);
            else if (eta != null && eta.isFocused()) eta.mouseClicked(mx, my, 0);
            return;
        }
    }
    void drag(int mx, int my) {
        if (scrollable && bar.onMouseDrag(new Point(mx, my), 0)) move(bar.getCurrentScroll());
    }
    void up(int mx, int my) { bar.onMouseUp(new Point(mx, my), 0); }
    private void move(int n) {
        int newPos = Math.clamp(n, 0, Math.max(0, count - visible));
        if (first != newPos) { first = newPos; dirty = true; }
    }
    void scroll(int delta) {
        if (d != null && (delta < 0 && first == 0 && d.offset() > 0 || delta > 0 && first + visible >= count && d.next()))
            send(Op.PAGE, Integer.signum(delta), 0);
        else move(first + delta);
    }

    private void cell(int left, int top, int width, int height, List<Component> tip, Runnable action, Paint paint) {
        cells.add(new Cell(new Rect2i(left, top, Math.max(0, width), height), tip, action, paint));
    }
    private String fit(String value, int width) {
        if (font.width(value) <= width) return value;
        return font.plainSubstrByWidth(value, Math.max(0, width - font.width("..."))) + "...";
    }
    private void label(int left, int top, int width, Component text, int color, List<Component> tip) {
        String v = fit(text.getString(), width);
        cell(left, top, width, 11, tip, null, (g, hot) -> g.drawString(font, v, left, top + 1, color, false));
    }
    private void action(int left, int top, int width, Component text, boolean on, Component tip, Runnable click) {
        String s = fit(text.getString(), width - 4);
        int tx = left + (width - font.width(s)) / 2;
        cell(left, top, width, 15, List.of(tip), click, (g, hot) -> {
            if (modular) {
                (on ? GuiTextures.DISPLAY : GuiTextures.BUTTON).draw(g, 0, 0, left, top, width - 1, 15);
                if (hot) g.fill(left + 1, top + 1, left + width - 2, top + 14, 0x35ffffff);
                g.drawString(font, s, tx, top + 3, on ? GuiStyle.DARK_ACCENT : GuiStyle.LIGHT_TEXT, false);
            } else {
                g.fill(left, top, left + width - 1, top + 14, hot ? 0x80ffffff : on ? 0x35008cac : 0x32ffffff);
                g.fill(left, top + 13, left + width - 1, top + 14, on ? LINK : 0xff969696);
                g.drawString(font, s, tx, top + 3, on || hot ? LINK : INK, false);
            }
        });
    }
    private void icon(int left, int top, Icon icon, Component tip, Runnable click) {
        cell(left, top, 18, 18, List.of(tip), click, (g, hot) -> {
            if (modular) GuiTextures.BUTTON.draw(g, 0, 0, left, top, 18, 18);
            else Icon.TOOLBAR_BUTTON_BACKGROUND.getBlitter().dest(left + 1, top + 1).blit(g);
            if (hot) g.fill(left + 1, top + 1, left + 17, top + 17, 0x70ffffff);
            icon.getBlitter().dest(left + 1, top + 1).blit(g);
        });
    }
    private String number(String n, boolean compact) {
        if (n.isEmpty()) return n;
        var amount = new BigInteger(n);
        return decimal(amount, compact) + (d.key() instanceof AEFluidKey ? " mB" : "");
    }
    private String decimal(BigInteger amount, boolean compact) {
        int group = (amount.abs().toString().length() - 1) / 3;
        String s;
        if (compact && group >= 2) {
            String suffix = group <= 6 ? "KMGTPE".substring(group - 1, group) : "e" + (group * 3);
            s = new BigDecimal(amount, group * 3).setScale(2, RoundingMode.DOWN).stripTrailingZeros().toPlainString() + suffix;
        } else s = String.format(Locale.ROOT, "%,d", amount);
        return s;
    }
    // Keep exact server values in the tooltip. Shorten only our own quantity arguments.
    private Component abbreviate(Component value) {
        if (!(value.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t)
                || !t.getKey().startsWith("gtl_enhancedcore.material_trace.") || !value.getSiblings().isEmpty()) return value;
        Object[] args = t.getArgs().clone();
        if (args.length == 1 && (t.getKey().endsWith(".mb") || t.getKey().endsWith(".pieces"))) {
            String digits = (args[0] instanceof Component c ? c.getString() : String.valueOf(args[0])).replace(",", "");
            if (digits.length() <= 60 && digits.matches("-?[0-9]+")) args[0] = decimal(new BigInteger(digits), true);
        } else {
            for (int i = 0; i < args.length; i++) if (args[i] instanceof Component child) args[i] = abbreviate(child);
        }
        return Component.translatable(t.getKey(), args).setStyle(value.getStyle());
    }
    private List<Component> identity(AEKey key) {
        var tip = new ArrayList<>(AEKeyRendering.getTooltip(key));
        tip.add(Component.literal(key.getId().toString()));
        var tag = key.toTagGeneric().toString();
        tip.add(Component.literal(tag));
        if (view != null) tip.add(tr("stamp", CLOCK.format(Instant.ofEpochMilli(view.time())), view.revision()));
        return tip;
    }
    private int header() {
        icon(x, y, Icon.ARROW_LEFT, Component.translatable("gui.back"), MaterialClient::back);
        if (d == null) {
            label(x + 22, y + 4, w - 22, tr("pick_variant"), INK, List.of(tr("pick_variant")));
            return y + 21;
        }
        var key = d.key();
        var tip = identity(key);
        cell(x + 20, y, 18, 18, tip, null, (g, hot) -> {
            Icon.SLOT_BACKGROUND.getBlitter().dest(x + 20, y).blit(g);
            AEKeyRendering.drawInGui(Minecraft.getInstance(), g, x + 21, y + 1, key);
        });
        if (d.tab() != Tab.CHOOSE)
            icon(x + w - 18, y, d.low() >= 0 || d.eta() >= 0 ? Icon.REDSTONE_HIGH : Icon.REDSTONE_LOW, tr("alerts"),
                    () -> { if (d.tab() == Tab.ALERTS) MaterialClient.back(); else send(Op.TAB, Tab.ALERTS.ordinal(), 0); });
        String exact = d.stock() < 0 ? "" : number(Long.toString(d.stock()), false);
        String stock = d.stock() < 0 ? "" : number(Long.toString(d.stock()), true);
        Component value = d.virtual() ? tr("virtual_short") : d.stock() < 0 ? Component.empty() : tr("stock", stock);
        Component full = d.virtual() ? tr("virtual") : tr("stock", exact);
        int sw = font.width(value);
        if (sw > w - 74) { value = Component.literal(stock); sw = font.width(value); }
        int right = x + w - 21;
        label(x + 41, y, w - 62, key.getDisplayName(), INK, tip);
        label(right - sw, y + 11, sw, value, LINK, List.of(full, tr("stock_hint")));
        if (frozen) label(x + 41, y + 11, w - 66 - sw, tr("live"), LINK, List.of(tr("frozen")));
        return y + 24;
    }
    private int tabs(int top) {
        var tab = d.tab();
        boolean regular = tab == Tab.HOLDINGS || tab == Tab.ORDER || tab == Tab.FLOW || tab == Tab.TRAIL;
        if (!regular) return top;
        int unit = w / 4;
        for (int i = 0; i < 3; i++) {
            int which = i;
            var title = tr(switch (i) { case 0 -> "holdings"; case 1 -> "flow"; default -> "trail"; });
            action(x + unit * i, top, unit, title, tab == Tab.values()[i] || i == 0 && tab == Tab.ORDER,
                    i == 2 ? tr("start") : title, () -> send(Op.TAB, which, 0));
        }
        int left = x + unit * 3;
        var scope = tr(d.scoped() ? "this_order" : "network");
        var network = tr("network_id", Long.toHexString(d.generation()));
        if (d.switchable()) action(left, top, w - 3 * unit, scope, d.scoped(), tr("switch", network), () -> send(Op.SCOPE, 0, 0));
        else label(left + 3, top + 2, w - 3 * unit - 3, scope, SOFT, List.of(network));
        return top + 17;
    }
    private int controls(int top) {
        if (d.tab() == Tab.FLOW || d.tab() == Tab.RANK) {
            for (int i = 0; i < 3; i++) {
                int window = i == 0 ? 1 : i == 1 ? 10 : 60;
                var label = tr("window", window);
                action(x + i * w / 3, top, w / 3, label, window == d.window(), label, () -> send(Op.WINDOW, window, 0));
            }
            return top + 17;
        }
        if (d.tab() == Tab.TRAIL) {
            if (d.active()) action(x, top, w, tr("stop"), false, tr("stop"), () -> send(Op.STOP, 0, 0));
            else if (d.scoped()) action(x, top, w, tr("watch_network"), false, tr("watch_network"), () -> send(Op.SCOPE, 0, 0));
            else {
                int unit = Math.min(34, w / 7);
                for (int i = 0; i < 3; i++) {
                    int duration = i == 0 ? 1 : i == 1 ? 5 : 10;
                    action(x + unit * i, top, unit, Component.literal(duration + "m"), duration == minutes, tr("window", duration),
                            () -> { minutes = duration; dirty = true; });
                }
                int left = x + 3 * unit, rest = w - unit * 3;
                action(left, top, rest / 2, tr(once ? "once" : "repeat"), once, tr("once_hint"), () -> { once = !once; dirty = true; });
                action(left + rest / 2, top, rest - rest / 2, tr("go"), false, tr("start"), () -> send(Op.START, minutes, once ? 1 : 0));
            }
            return top + 17;
        }
        if (d.tab() == Tab.ALERTS) {
            int half = w / 2;
            boolean empty = !low.getValue().isEmpty() && low.getValue().chars().allMatch(c -> c == '0');
            field(low, x, top, half, tr(empty ? "empty_threshold" : "low"), tr("low_hint"));
            field(eta, x + half, top, w - half, tr("minutes"), tr("minutes_hint"));
            action(x, top + 17, half, tr("save"), false, tr("alert_hint"), this::save);
            action(x + half, top + 17, w - half, tr("disable"), false, tr("disable"), () -> send(Op.SAVE, -1, -1));
            return top + 34;
        }
        return top;
    }
    private void field(EditBox box, int left, int top, int width, Component name, Component tip) {
        int margin = Math.min(width / 2, font.width(name) + 6);
        label(left + 1, top + 2, margin - 2, name, SOFT, List.of(tip));
        box.setX(left + margin + 2); box.setY(top + 3); box.setWidth(width - margin - 7);
        cell(left + margin, top, width - margin - 2, 15, List.of(tip), () -> edit(box), (g, hot) -> {
            g.fill(left + margin, top, left + width - 2, top + 14, box.isFocused() ? LINK : 0xff454545);
            box.render(g, 0, 0, 0);
        });
    }
    private void row(Row row, int index, int top, int width) {
        var tip = new ArrayList<Component>();
        tip.add(row.text());
        String quantity = number(row.amount(), true);
        if (!row.amount().isEmpty()) tip.add(Component.literal(number(row.amount(), false)));
        if (!row.detail().getString().isEmpty()) tip.add(row.detail());
        tip.add(tr("stamp", CLOCK.format(Instant.ofEpochMilli(view.time())), view.revision()));
        int right = x + width - (row.link() ? 15 : 4);
        int amount = right - font.width(quantity);
        String label = fit(row.text().getString(), amount - x - 7);
        cell(x, top, width, 16, tip, row.link() ? () -> send(Op.ROW, index, 0) : null, (g, hot) -> {
            g.fill(x, top, x + width, top + 15, hot ? 0x75ffffff : (index & 1) == 0 ? 0x22ffffff : 0x12000000);
            int ink = modular ? GuiStyle.DARK_TEXT : INK;
            int accent = modular ? GuiStyle.DARK_ACCENT : meter ? 0xff204a80 : LINK;
            g.drawString(font, label, x + 3, top + 3, row.link() ? accent : ink, false);
            if (!quantity.isEmpty()) g.drawString(font, quantity, amount, top + 3, ink, false);
            if (row.link()) {
                if (modular) g.drawString(font, ">", x + width - 9, top + 3, accent, false);
                else Icon.ARROW_RIGHT.getBlitter().dest(x + width - 16, top).blit(g);
            }
        });
    }
    /** On short terminals an active, paged trail otherwise leaves room for one transfer.
     * The three native controls share one row and the complete time range stays visible. */
    private int trailPages(int top) {
        int unit = w / 3;
        if (d.offset() > 0) action(x, top, unit, tr("prev"), false, tr("prev"), () -> send(Op.PAGE, -1, 0));
        else label(x + 3, top + 2, unit - 3, Component.literal("1–" + d.rows().size()), SOFT, List.of(d.headline()));
        action(x + unit, top, w - 2 * unit, tr("stop"), false, tr("stop"), () -> send(Op.STOP, 0, 0));
        if (d.next()) action(x + w - unit, top, unit, tr("next"), false, tr("next"), () -> send(Op.PAGE, 1, 0));
        else label(x + w - unit + 3, top + 2, unit - 3,
                Component.literal((d.offset() + 1) + "–" + (d.offset() + d.rows().size())), SOFT, List.of(d.headline()));
        label(x + 2, top + 17, w - 4, d.note(), SOFT, List.of(d.headline(), d.note()));
        return top + 30;
    }
    private void layout() {
        dirty = false;
        language = Language.getInstance();
        cells.clear();
        int top = header();
        boolean pages = d != null && (d.next() || d.offset() > 0);
        if (pages && d.tab() == Tab.TRAIL && d.active() && h < 163) {
            top = trailPages(tabs(top));
            pages = false;
        } else if (d != null) {
            top = tabs(top);
            var headline = d.headline();
            var note = invalid ? tr("invalid") : d.note();
            var display = font.width(headline) <= w - 4 ? headline : abbreviate(headline);
            label(x + 2, top, w - 4, display, LINK, List.of(headline, note));
            label(x + 2, top + 12, w - 4, note, invalid ? 0xff882424 : SOFT, List.of(note));
            top = controls(top + 25);
        }
        count = d == null ? choices.size() : d.rows().size();
        int step = d == null ? 19 : 16;
        int room = y + h - top;
        if (pages && room >= 36) {
            room -= 17;
            int row = y + h - 16;
            if (d.offset() > 0) action(x, row, w / 3, tr("prev"), false, tr("prev"), () -> send(Op.PAGE, -1, 0));
            if (d.next()) action(x + w * 2 / 3, row, w / 3, tr("next"), false, tr("next"), () -> send(Op.PAGE, 1, 0));
            label(x + w / 3 + 4, row + 2, w / 3, Component.literal((d.offset() + 1) + "–" + (d.offset() + count)), SOFT, List.of());
        }
        displayTop = top - 3;
        displayHeight = Math.max(1, room + 4);
        visible = Math.max(1, room / step);
        int max = Math.max(0, count - visible);
        first = toEnd ? max : Math.min(first, max);
        toEnd = false;
        scrollable = max > 0 && room >= 20;
        int width = w;
        if (scrollable) {
            int size = bar.getBounds().getWidth();
            bar.setPosition(new Point(x + w - size, top));
            bar.setHeight(room - 1);
            bar.setRange(0, max, visible);
            bar.setCurrentScroll(first);
            width -= size + 3;
        }
        for (int i = first; i < Math.min(count, first + visible); i++) {
            int rowY = top + step * (i - first);
            if (d != null) row(d.rows().get(i), i, rowY, width);
            else {
                var value = choices.get(i);
                var name = fit(value.getDisplayName().getString(), width - 22);
                int span = width;
                cell(x, rowY, width, 18, identity(value), () -> MaterialClient.choose(value), (g, hot) -> {
                    g.fill(x, rowY, x + span, rowY + 18, hot ? 0x80ffffff : 0x33ffffff);
                    AEKeyRendering.drawInGui(Minecraft.getInstance(), g, x + 1, rowY + 1, value);
                    g.drawString(font, name, x + 21, rowY + 5, LINK, false);
                });
            }
        }
    }
    private Rect2i machineBounds(ModularUIGuiContainer host) {
        if (machineHost == null || machineHost.get() != host || hostWidth != host.width || hostHeight != host.height) {
            machineHost = new java.lang.ref.WeakReference<>(host);
            hostWidth = host.width;
            hostHeight = host.height;
            machineRect = null;
            for (var element : host.modularUI.getFlatVisibleWidgetCollection()) {
                if (!(element instanceof FaultPanel || element instanceof ParallelPanel)) continue;
                var size = element.getSize();
                machineRect = new Rect2i(element.getPositionX(), element.getPositionY(), size.width, size.height);
                break;
            }
        }
        return machineRect;
    }
    void draw(Screen screen, GuiGraphics g, int mx, int my) {
        int border = 0;
        boolean full = false;
        int width = Math.min(218, screen.width - 12), height = Math.min(164, screen.height - 14);
        int left = (screen.width - width) / 2, top = (screen.height - height) / 2;
        var machine = screen instanceof ModularUIGuiContainer gui ? machineBounds(gui) : null;
        var recipes = MaterialClient.jei == null ? null : MaterialJei.bounds(screen);
        modular = machine != null;
        meter = screen instanceof ProductionScreen;
        if (modular) {
            left = machine.getX() + 6;
            top = machine.getY() + 6;
            width = machine.getWidth() - 12;
            height = machine.getHeight() - 12;
        } else if (meter) {
            left = (screen.width - 310) / 2 + 12;
            top = (screen.height - 228) / 2 + 33;
            width = 286;
            height = 184;
        } else if (screen instanceof TracePanel.Host host) {
            var rect = host.trace$panel().materialBounds();
            left = rect.getX(); top = rect.getY(); width = rect.getWidth(); height = rect.getHeight();
        } else if (recipes != null) {
            left = recipes.getX(); top = recipes.getY();
            width = recipes.getWidth(); height = recipes.getHeight();
        } else if (screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen inventory) {
            // The avatar and armor slots start at the top bevel. Cover their entire work area.
            AbstractContainerScreen<?> menu = inventory;
            left = menu.getGuiLeft() + 6; top = menu.getGuiTop() + 6;
            width = menu.getXSize() - 12; height = menu.getYSize() - 12;
        } else if (screen instanceof AbstractContainerScreen<?> menu) {
            left = menu.getGuiLeft() + 7;
            boolean monitor = screen instanceof MaterialClient.Monitor;
            top = menu.getGuiTop() + (monitor ? 22 : 17);
            width = menu.getXSize() - 14;
            height = menu.getYSize() - (monitor ? 120 : 111);
            // The crafting result slot protrudes into a notch on the right of the AE skin.
            // Join the top and bottom bevels while the grid is being used for the subpage.
            if (screen instanceof CraftingTermScreen<?>) border = menu.getGuiLeft() + menu.getXSize() - 2;
            // Very short terminals need the whole inner area for one page, including its footer.
            if (height < 103) {
                height = menu.getYSize() - (monitor ? 30 : 25);
                full = true;
                if (!monitor && menu.getXSize() > 176) border = menu.getGuiLeft() + menu.getXSize();
            }
        }
        width = Math.clamp(width, Math.min(156, screen.width - 8), screen.width - 8);
        height = Math.clamp(height, Math.min(103, screen.height - 8), screen.height - 8);
        top = Math.clamp(top, 4, screen.height - height - 4);
        left = Math.clamp(left, 4, screen.width - width - 4);
        if (left != x || y != top || w != width || h != height || language != Language.getInstance()) dirty = true;
        x = left; y = top; w = width; h = height;
        if (dirty) layout();
        g.pose().pushPose();
        g.pose().translate(0, 0, 399);
        try {
            if (modular) {
                GuiTextures.BACKGROUND.draw(g, mx, my, x - 6, y - 6, w + 12, h + 12);
                if (count > 0 && d != null) GuiTextures.DISPLAY.draw(g, mx, my, x - 3, displayTop, w + 6, displayHeight);
            } else if (meter) {
                g.fill(x - 4, y - 3, x + w + 4, y + h + 3, 0xffcbccd4);
                g.fill(x - 2, displayTop, x + w + 2, displayTop + displayHeight, 0xffdedee6);
            } else if (border > 0 && border < screen.width) {
                int edge = y + h + (full ? 5 : 1);
                g.fill(x - 2, y - 1, border - 3, edge, BG);
                g.fill(border - 3, y - 1, border - 1, edge, 0xff555555);
                g.fill(border - 1, y - 1, border, edge, 0xff000000);
                g.fill(x + 166, edge, border - 1, edge + 2, 0xff555555);
                g.fill(x + 166, edge + 2, border, edge + 3, 0xff000000);
            } else g.fill(x - 2, y - 1, x + w + 2, y + h + 2, BG);
            // The order table keeps its previous scroll position while this subpage uses its own bar.
            if (screen instanceof TracePanel.Host) g.fill(x + w, y - 1, x + w + 19, y + h + 1, BG);
            List<Component> tooltip = null;
            for (var c : cells) {
                boolean hot = c.area.contains(mx, my);
                c.paint.draw(g, hot);
                if (hot && !c.tip.isEmpty()) tooltip = c.tip;
            }
            if (scrollable) {
                var b = bar.getBounds();
                g.fill(b.getX(), b.getY(), b.getX() + b.getWidth(), b.getY() + b.getHeight(), 0xff8b8b8b);
                bar.drawForegroundLayer(g, b, new Point(mx, my));
            }
            if (tooltip != null) g.renderComponentTooltip(font, tooltip, mx, my);
        } finally { g.pose().popPose(); }
    }
}
