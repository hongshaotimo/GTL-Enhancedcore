package com.gtl.enhancedcore.client.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.*;
import static com.gtl.enhancedcore.common.gui.GuiStyle.*;

import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Layout and translations are cached for one visible page. Drawing performs no queries or decoding. */
public final class FaultView {
    private static final ResourceLocation ATLAS = GTLEnhancedcore.id("textures/gui/ore_terminal.png");
    private static final Pattern NUMBER = Pattern.compile("(?<![a-zA-Z0-9_.-])[0-9]{6,}(?![a-zA-Z0-9_.-])");
    private static final int LIGHT = 0xff30303e, DIM = 0xff51556b, BLUE = 0xff204a80;
    private final boolean meter;
    private final Consumer<Intent> sink;
    private final int width, height;
    private final List<Cell> cells = new ArrayList<>();
    private CompoundTag data;
    private Font font;
    private Language language;
    private Tab tab;
    private int actions, sequence;
    private long token, revision, view;
    private record Cell(int x, int y, int w, int h, String label, int dx, int color, boolean button,
                        boolean selected, Action action, int arg, List<Component> hint) {
        boolean over(double a, double b) { return a >= x && b >= y && a < x + w && b < y + h; }
    }
    public FaultView(boolean meter, Consumer<Intent> sink) {
        this.meter = meter;
        this.sink = sink;
        width = meter ? 292 : 246;
        height = meter ? 188 : 184;
    }
    public void open() {
        token = revision = 0;
        view = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        data = null;
        cells.clear();
        send(Action.OPEN, 0);
    }
    public void pulse() { send(token == 0 ? Action.OPEN : Action.POLL, 0); }
    public String address() { return data == null ? "" : data.getString("address"); }
    public void leave() {
        if (view != 0 && token != 0) send(Action.LEAVE, 0);
        view = token = revision = 0;
        actions = 0;
        data = null;
        cells.clear();
    }
    private boolean allowed(Action op) { return (actions & op.mask()) != 0; }
    private void send(Action action, int arg) {
        if (view == 0 || sequence == Integer.MAX_VALUE) return;
        sink.accept(new Intent(token, revision, view, ++sequence, action, arg));
    }
    public void accept(CompoundTag packet) {
        if (packet == null || packet.getLong("session") <= 0 || packet.getLong("revision") <= revision
                || packet.getList("rows", Tag.TAG_COMPOUND).size() > ROWS
                || (meter || view != 0) && packet.getLong("view") != view
                || token != 0 && packet.getLong("session") != token) return;
        try {
            tab = Tab.valueOf(packet.getString("tab"));
            data = packet;
            token = packet.getLong("session");
            view = packet.getLong("view");
            revision = packet.getLong("revision");
            actions = packet.getInt("actions");
            rebuild();
        } catch (RuntimeException malformed) { cells.clear(); data = null; actions = 0; }
    }
    public void click(double x, double y) {
        for (var c : cells) if (c.action != null && c.over(x, y)) { send(c.action, c.arg); return; }
    }
    public void scroll(double delta) {
        Action step = delta > 0 ? Action.PREV : Action.NEXT;
        if (delta != 0 && allowed(step)) send(step, 0);
    }
    public boolean back() {
        if (!allowed(Action.BACK)) return false;
        send(Action.BACK, 0);
        return true;
    }
    public static String text(String key, Object... args) {
        return Component.translatable("gtl_enhancedcore.fault_history." + key, args).getString();
    }
    private static String get(CompoundTag tag, String key) {
        if (!tag.contains(key)) return "";
        var c = Component.Serializer.fromJson(tag.getString(key));
        return c == null ? "" : c.getString();
    }
    private static String compact(String value) {
        return NUMBER.matcher(value).replaceAll(m -> {
            if (m.group().length() > 30) return m.group().charAt(0) + "." + m.group().substring(1, 3)
                    + "…×10^" + (m.group().length() - 1);
            int n = Math.min(6, (m.group().length() - 1) / 3);
            return new BigDecimal(m.group()).movePointLeft(3 * n).setScale(1, RoundingMode.DOWN)
                    .stripTrailingZeros().toPlainString() + " kMGTPE".charAt(n);
        });
    }
    private String fit(String value, int w) {
        if (font.width(value) <= w) return value;
        String small = compact(value);
        return font.width(small) <= w ? small : font.plainSubstrByWidth(small, Math.max(0, w - font.width("…"))) + "…";
    }
    private void cell(int x, int y, int w, int h, String label, int color, boolean button, boolean selected,
                      boolean center, Action action, int arg, String hint) {
        if (w < 1) return;
        int pad = button ? 3 : 1;
        String line = fit(label, w - pad * 2);
        if (!line.equals(label) && !hint.contains(label)) hint = label + (hint.isEmpty() ? "" : "\n" + hint);
        var tooltip = hint.isBlank() ? List.<Component>of() : hint.lines().map(v -> (Component)Component.literal(v)).toList();
        cells.add(new Cell(x, y, w, h, line, center ? (w - font.width(line)) / 2 : pad, color,
                button, selected, action, arg, tooltip));
    }
    private void btn(int x, int y, int w, String label, Action op, int arg, boolean on, String hint) {
        cell(x, y, w, 18, label, meter ? LIGHT : LIGHT_TEXT, true, on, true, allowed(op) ? op : null, arg, hint);
    }
    private void title(int x, int y, int w, String label, int color, String tip) {
        cell(x, y, w, 15, label, color, false, false, false, null, 0, tip);
    }
    private String period(int n) { return text(n == 0 ? "one" : n == 1 ? "ten" : "hour"); }
    private int ink(int tone) {
        if (meter) return switch (tone) {
            case 1 -> 0xff216147;
            case 2 -> 0xff962c39;
            case 3 -> 0xff804811;
            default -> LIGHT;
        };
        return switch (tone) {
            case 1 -> DARK_ACCENT;
            case 2 -> DARK_ERROR;
            case 3 -> DARK_WARNING;
            default -> DARK_TEXT;
        };
    }
    private void header() {
        int right = width - 4;
        boolean filtered = data.getBoolean("filter");
        String filterLabel = text(filtered ? "open" : "all");
        String title = get(data, "title"), note = get(data, "note");
        int basic = meter ? LIGHT : LIGHT_TEXT, focus = meter ? BLUE : LIGHT_ACCENT;
        int n = data.getInt("window");
        if (tab == Tab.LIST) {
            int gap = 3, start = 4;
            if (allowed(Action.BACK)) {
                btn(start, 4, 40, text("back"), Action.BACK, 0, false, "");
                start += 43;
            }
            int count = meter ? 4 : 3, w = (right - start - gap * (count - 1)) / count;
            btn(start, 4, w, text("history"), Action.LIST, 0, true, "");
            start += w + gap;
            btn(start, 4, w, text("stats"), Action.STATS, 0, false, "");
            start += w + gap;
            if (meter) {
                btn(start, 4, w, text("rank"), Action.RANK, 0, false, "");
                start += w + gap;
            }
            btn(start, 4, right - start, filterLabel, Action.FILTER, 0, filtered, text("filter_tip"));
            int noteW = Math.min(width - 66, font.width(note) + 4);
            title(5, 24, right - noteW - 8, title, basic, "");
            title(right - noteW, 24, noteW, note, focus, text("coverage_tip"));
        } else if (tab == Tab.RANK) {
            int start = 4;
            btn(start, 4, 40, text("back"), Action.BACK, 0, false, "");
            start += 43;
            int w = (width - 116) / 3;
            for (int i = 0; i < 3; i++) {
                btn(start, 4, w, text("sort" + i), Action.SORT, i, data.getInt("sort") == i, "");
                start += w + 2;
            }
            btn(start, 4, right - start, filterLabel, Action.FILTER, 0, filtered, text("filter_tip"));
            title(5, 24, right - 9, title + " · " + note, focus, text("rank_tip_full"));
        } else if (tab == Tab.STATS) {
            btn(4, 4, 41, text("back"), Action.BACK, 0, false, "");
            int w = (width - 54) / 3;
            for (int i = 0; i < 3; i++) btn(48 + i * (w + 1), 4, w, period(i), Action.WINDOW, i, n == i, "");
            int w2 = Math.min(width - 66, font.width(note) + 5);
            title(5, 24, right - w2 - 9, title, basic, "");
            title(right - w2, 24, w2, note, focus, text("coverage_tip"));
        } else {
            btn(4, 4, 44, text("back"), Action.BACK, 0, false, "");
            title(52, 6, right - 54, title, data.getBoolean("active") ? LIGHT_ERROR : focus, "");
            title(5, 24, right - 9, note, basic, "");
        }
    }
    private void rows() {
        var rows = data.getList("rows", Tag.TAG_COMPOUND);
        int x = 8, body = width - 16;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.getCompound(i);
            int y = 44 + i * 17, tone = row.getByte("tone");
            boolean event = tab == Tab.LIST || tab == Tab.GROUP;
            boolean rank = tab == Tab.RANK;
            if (event || rank) {
                String a = get(row, "c0"), b = get(row, "c1"), c = get(row, "c2"), d = get(row, "c3");
                String extra = get(row, "c4");
                String hint = a + "  " + b + "\n" + c + " · " + d + (extra.isBlank() ? "" : "\n" + extra);
                int aw = rank ? 85 : 49, cw = Math.max(rank ? 32 : 44, Math.min(69, font.width(c) + 4));
                int dw = Math.max(rank ? 49 : 42, Math.min(68, font.width(d) + 4));
                int bw = body - aw - cw - dw;
                int[] widths = {aw, bw, cw, dw};
                String[] columns = {a, b, c, d};
                int left = x;
                for (int j = 0; j < 4; j++) {
                    cell(left, y, widths[j], 17, columns[j], ink(j == 1 || j == 3 ? tone : 0), false, false,
                            j >= 2, Action.SELECT, i, hint);
                    left += widths[j];
                }
            } else {
                cell(x, y, body, 17, get(row, "c0"), ink(tone), false, false, false, null, 0, "");
            }
        }
        String empty = get(data, "empty");
        if (!empty.isEmpty()) cell(x, 80, body, 22, empty, ink(0), false, false, true, null, 0, "");
        if (tab == Tab.ACTIONS) {
            int i = 0, w = (body - 4) / 2;
            for (var op : List.of(Action.ORDER, Action.MATERIAL, Action.PARALLEL, Action.CONTROL, Action.PATTERN, Action.TRAVEL)) {
                if (!allowed(op)) continue;
                btn(x + i % 2 * (w + 4), 46 + 17 * rows.size() + (i / 2) * 21, w, action(op), op, 0, false, "");
                i++;
            }
        }
    }
    private static String action(Action op) { return text("act." + op.name().toLowerCase(Locale.ROOT)); }
    private void footer() {
        int y = height - 23;
        String notice = get(data, "notice");
        if (tab == Tab.DETAIL && allowed(Action.MORE)) {
            int x = 4;
            for (var op : List.of(Action.ORDER, Action.PARALLEL, Action.MATERIAL)) if (allowed(op)) {
                btn(x, y, (width - 14) / 3, action(op), op, 0, false, "");
                x += (width - 14) / 3 + 3;
                break;
            }
            int w = (width - x - 7) / 2;
            btn(x, y, w, text("more"), Action.MORE, 0, false, "");
            btn(x + w + 3, y, w, text("actions"), Action.ACTIONS, 0, false, "");
        } else {
            int area = width - 8;
            if (allowed(Action.PREV) || allowed(Action.NEXT)) {
                int at = width - 89;
                int pages = data.getInt("pages");
                String count = data.getInt("page") + (pages == 0 ? "" : "/" + pages);
                btn(at, y, 19, "‹", Action.PREV, 0, false, "");
                cell(at + 20, y, 45, 18, count, meter ? DIM : LIGHT_SECONDARY, false, false, true, null, 0, "");
                btn(at + 66, y, 19, "›", Action.NEXT, 0, false, "");
                area -= 85;
            }
            if (tab == Tab.LIST && meter && allowed(Action.PARALLEL)) {
                String label = get(data, "parallel");
                int w = Math.min(area, 206);
                btn(4, y, w, label, Action.PARALLEL, 0, false, text("parallel_min") + "\n" + label);
            } else if (tab == Tab.RANK) {
                int n = data.getInt("window");
                btn(4, y, 68, period(n), Action.WINDOW, (n + 1) % 3, false, text("cycle_tip"));
                title(76, y + 2, area - 73, text("rank_units"), DIM, text("rank_tip_full"));
            } else if (tab == Tab.STATS || tab == Tab.LIST || tab == Tab.GROUP) {
                title(5, y + 2, area, text(tab == Tab.STATS ? "basis_short" : "retention"), LIGHT_SECONDARY,
                        text(tab == Tab.STATS ? "coverage_tip" : "retention_tip"));
            }
        }
        if (data.getBoolean("clipped") && notice.isEmpty()) {
            var line = cells.stream().filter(c -> c.y == 24).findFirst().orElse(null);
            if (line != null) {
                cells.remove(line);
                title(line.x, line.y, line.w, text("partial") + " · " + line.label,
                        LIGHT_WARNING, text("clipped") + "\n" + get(data, "note"));
            }
        }
        if (!notice.isEmpty()) {
            cells.removeIf(c -> c.y >= 24 && c.y < 40);
            title(5, 24, width - 10, notice, LIGHT_WARNING, get(data, "note"));
        }
    }
    private void rebuild() {
        font = Minecraft.getInstance().font;
        language = Language.getInstance();
        cells.clear();
        if (data != null) { header(); rows(); footer(); }
    }
    private static void atlas(GuiGraphics g, int x, int y, int u, int v, int w) {
        g.blit(ATLAS, x, y, (float)u, (float)v, w, 18, 512, 256);
    }
    private void button(GuiGraphics g, Cell c, boolean hover, int mx, int my) {
        if (meter) {
            int v = 2 + 20 * (c.action == null ? 3 : hover ? 1 : c.selected ? 2 : 0);
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            atlas(g, c.x, c.y, 320, v, 3);
            for (int i = 3; i < c.w - 3; i += 118) atlas(g, c.x + i, c.y, 323, v, Math.min(c.w - 3 - i, 118));
            atlas(g, c.x + c.w - 3, c.y, 441, v, 3);
        } else {
            GuiTextures.BUTTON.draw(g, mx, my, c.x, c.y, c.w, c.h);
            if (hover || c.selected) g.fill(c.x + 2, c.y + 2, c.x + c.w - 2, c.y + c.h - 2,
                    hover ? 0x462fabb7 : 0x34266175);
        }
    }
    public List<Component> draw(GuiGraphics g, int x, int y, int mouseX, int mouseY) {
        if (font != Minecraft.getInstance().font || language != Language.getInstance()) rebuild();
        int mx = mouseX - x, my = mouseY - y;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        if (meter) {
            g.fill(1, 39, width - 1, 152, 0xfff4f4f7);
            g.fill(1, 39, width - 2, 151, 0xff878fa5);
            g.fill(2, 40, width - 2, 151, 0xffdedee6);
        } else {
            GuiTextures.BACKGROUND.draw(g, mx, my, 0, 0, width, height);
            GuiTextures.DISPLAY.draw(g, mx, my, 3, 39, width - 6, 113);
        }
        if (data == null) g.drawString(font, text("collecting"), 8, 66, ink(0), false);
        List<Component> tip = List.of();
        for (int i = 0; i < cells.size(); i++) {
            var c = cells.get(i);
            boolean over = c.over(mx, my);
            if (over && !c.hint.isEmpty()) tip = c.hint;
            if (c.button) button(g, c, over && c.action != null, mx, my);
            if (c.action == Action.SELECT && my >= c.y && my < c.y + c.h && mx >= 8 && mx < width - 8)
                g.fill(c.x, c.y, c.x + c.w, c.y + c.h, meter ? 0x888ac3ed : 0x483e999e);
            g.drawString(font, c.label, c.x + c.dx, c.y + (c.h - 8) / 2, c.color, false);
        }
        g.pose().popPose();
        return tip;
    }
}
