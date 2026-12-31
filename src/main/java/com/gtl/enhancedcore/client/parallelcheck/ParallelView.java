package com.gtl.enhancedcore.client.parallelcheck;

import static com.gtl.enhancedcore.common.gui.GuiStyle.*;
import static com.gtl.enhancedcore.common.parallelcheck.ParallelPanel.*;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gtl.enhancedcore.common.parallelcheck.ParallelPanel;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;

/** Layout and visible rows are replaced only when the snapshot or active language changes. */
public final class ParallelView {
    private static final Pattern NUMBER = Pattern.compile("(?<![0-9])[0-9]{1,3}(?:,[0-9]{3}){2,}");
    private static final String[] SUFFIX = {"","k","M","G","T","P","E","Z","Y"};
    private record Cell(int x, int y, int w, int h, int action, boolean button, boolean active, int color,
                        String left, String right, int leftX, int rightX, ItemStack icon, List<Component> tip) {
        boolean hit(double a, double b) { return x <= a && a < x + w && y <= b && b < y + h; }
    }
    private final ParallelPanel panel;
    private final Font font = Minecraft.getInstance().font;
    private final List<Cell> cells = new ArrayList<>(20);
    private Frame previous;
    private Language language;

    public ParallelView(ParallelPanel panel) { this.panel = panel; }
    private static Component tr(String key, Object... args) {
        return Component.translatable("gtl_enhancedcore.parallel_check." + key, args);
    }
    private static String compact(String text) {
        return NUMBER.matcher(text).replaceAll(match -> {
            String digits = match.group().replace(",", "");
            int step = (digits.length() - 1) / 3;
            return step >= SUFFIX.length ? digits.substring(0, 1) + "." + digits.substring(1, 3) + "E" + (digits.length() - 1)
                    : new BigDecimal(digits).movePointLeft(3 * step).setScale(2, RoundingMode.DOWN)
                    .stripTrailingZeros().toPlainString() + SUFFIX[step];
        });
    }
    private String fit(String text, int width) {
        if (font.width(text) <= width) return text;
        String shortText = compact(text);
        if (font.width(shortText) <= width) return shortText;
        // Preserve the unit and the end of a long name as well as the beginning.
        int room = width - font.width("…");
        if (room < 8) return "…";
        String tail = font.plainSubstrByWidth(shortText, room / 3, true);
        return font.plainSubstrByWidth(shortText, room - font.width(tail)) + "…" + tail;
    }
    private void button(int x, int y, int w, int h, int action, Component label, boolean active) {
        String full = label.getString(), text = fit(full, w - 6);
        cells.add(new Cell(x, y, w, h, action, true, active, active ? DARK_ACCENT : LIGHT_TEXT, text, "",
                x + (w - font.width(text)) / 2, 0, ItemStack.EMPTY, List.of(label)));
    }
    // GT recipe type suppliers are UI-only. Resolve the category once when laying out a visible row.
    private static ItemStack icon(Row row) {
        if (row.role() == ADMISSION) {
            try {
                var type = com.gregtechceu.gtceu.api.registry.GTRegistries.RECIPE_TYPES.get(row.icon());
                if (type != null && type.getIconSupplier() != null) {
                    var item = type.getIconSupplier().get();
                    if (item != null && !item.isEmpty()) return item.copy();
                }
            } catch (RuntimeException ignored) { /* a third-party category can lack its icon */ }
            return Items.CRAFTING_TABLE.getDefaultInstance();
        }
        var item = row.icon() == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.get(row.icon()).getDefaultInstance();
        return (row.role() == JOB || row.role() == SELECTED) && item.isEmpty()
                ? Items.CRAFTING_TABLE.getDefaultInstance() : item;
    }
    private void line(int y, int h, Row row) {
        var left = row.text();
        var right = row.right();
        var icon = icon(row);
        int color = switch (row.role()) {
            case TITLE, LINK, SELECTED -> DARK_ACCENT;
            case NOTE -> DARK_SECONDARY;
            case TIP -> DARK_WARNING;
            default -> DARK_TEXT;
        };
        int x = icon.isEmpty() ? 11 : 30;
        String end = right == null ? "" : fit(right.getString(), 94);
        boolean arrow = row.action() > 0 && right == null;
        if (arrow) end = "›";
        int rightX = WIDTH - 11 - font.width(end);
        String full = left.getString(), title = fit(full, rightX - x - (end.isEmpty() ? 0 : 6));
        var tips = new ArrayList<Component>(3);
        if (!full.equals(title) || row.tooltip() != null || right != null && !right.getString().equals(end)) {
            tips.add(left);
            if (right != null) tips.add(right);
        }
        if (row.tooltip() != null) tips.add(row.tooltip());
        if (row.action() == DETAIL || row.action() >= PICK)
            tips.add(tr(row.action() >= PICK && panel.frame().mode() == DETAIL ? "open_stock" : "expand"));
        cells.add(new Cell(7, y, WIDTH - 14, h, row.action(), false, row.role() == SELECTED, color, title, end,
                x, rightX, icon, List.copyOf(tips)));
    }
    private void layout(Frame f) {
        cells.clear();
        language = Language.getInstance(); previous = f;
        int tab = f == null ? BATCH : f.mode();
        button(4, 3, 76, 18, BATCH, tr("batch_tab"), tab == BATCH || tab == DETAIL || tab == HISTORY);
        button(82, 3, 72, 18, THREADS, tr("thread_tab"), tab == THREADS);
        button(156, 3, 84, 18, RECENT, tr("recent_tab"), tab == RECENT);
        if (f == null) {
            line(31, 18, new Row(NOTE, tr("loading"), null, null, 0, null));
            return;
        }
        int n = f.rows().size();
        int gap = tab == BATCH && n <= 4 ? 25 : n <= 5 ? 21 : 18;
        for (int i = 0; i < n; i++) line(28 + i * gap, gap, f.rows().get(i));
        int mask = f.buttons();
        int count = Integer.bitCount(mask & ((1 << ORDER) | (1 << PATTERN) | (1 << MATERIAL) | (1 << FAULT) | (1 << LIVE)));
        if (count > 0) {
            int x = 4, w = (WIDTH - 8 + 2) / count;
            for (var cmd : new int[]{ORDER, PATTERN, MATERIAL, FAULT, LIVE}) {
                if ((mask & (1 << cmd)) == 0) continue;
                String key = switch (cmd) {
                    case ORDER -> "open_order";
                    case PATTERN -> "open_pattern";
                    case MATERIAL -> "open_stock";
                    case FAULT -> "open_history";
                    default -> "live";
                };
                button(x, 140, w - 2, 16, cmd, tr(key), false);
                x += w;
            }
        }
        if (f.accepts(BACK)) button(4, 158, 37, 16, BACK, tr("back"), false);
        if (f.accepts(PREV)) button(197, 158, 20, 16, PREV, Component.literal("‹"), false);
        if (f.accepts(NEXT)) button(220, 158, 20, 16, NEXT, Component.literal("›"), false);
        int x = f.accepts(BACK) ? 44 : 7, stop = f.accepts(PREV) || f.accepts(NEXT) ? 195 : 238;
        if ((mask & (1 << DEFAULT)) != 0) {
            button(x, 158, 17, 16, LOWER, Component.literal("−"), false); x += 19;
            button(stop - 17, 158, 17, 16, HIGHER, Component.literal("+"), false); stop -= 19;
            button(x, 158, stop - x, 16, DEFAULT, f.status(), false);
        } else if (f.status() != null || f.more() || f.page() > 0) {
            var label = f.status() == null ? Component.empty() : f.status().copy();
            if (f.more() || f.page() > 0) label.append("  ·  ").append(tr("page", f.page() + 1));
            String text = fit(label.getString(), stop - x - 2);
            cells.add(new Cell(x, 158, stop - x, 16, 0, false, false, LIGHT_SECONDARY, text, "",
                    x + (stop - x - font.width(text)) / 2, 0, ItemStack.EMPTY, List.of(label)));
        }
    }
    public void draw(GuiGraphics g, int mouseX, int mouseY) {
        if (previous != panel.frame() || language != Language.getInstance()) layout(panel.frame());
        int x = panel.getPositionX(), y = panel.getPositionY(), mx = mouseX - x, my = mouseY - y;
        List<Component> tips = List.of();
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        GuiTextures.BACKGROUND.draw(g, mx, my, 0, 0, WIDTH, HEIGHT);
        GuiTextures.DISPLAY.draw(g, mx, my, 4, 23, WIDTH - 8, 116);
        for (var cell : cells) {
            boolean hover = cell.hit(mx, my);
            if (cell.button) {
                (cell.active ? GuiTextures.DISPLAY : GuiTextures.BUTTON).draw(g, mx, my, cell.x, cell.y, cell.w, cell.h);
                if (hover) g.fill(cell.x + 2, cell.y + 2, cell.x + cell.w - 2, cell.y + cell.h - 2, 0x35ffffff);
            } else if (cell.active || hover && cell.action > 0) {
                g.fill(cell.x, cell.y, cell.x + cell.w, cell.y + cell.h, cell.active ? 0x3542b7c3 : 0x20ffffff);
            }
            int cy = cell.y + (cell.h - font.lineHeight) / 2;
            if (!cell.icon.isEmpty()) g.renderItem(cell.icon, cell.x + 2, cell.y + (cell.h - 16) / 2);
            g.drawString(font, cell.left, cell.leftX, cy, cell.color, false);
            if (!cell.right.isEmpty()) g.drawString(font, cell.right, cell.rightX, cy, cell.color, false);
            if (hover && !cell.tip.isEmpty() && (!cell.button || !cell.left.equals(cell.tip.getFirst().getString()))) tips = cell.tip;
        }
        g.pose().popPose();
        if (!tips.isEmpty() && panel.getGui() != null && panel.getGui().getModularUIGui() != null)
            panel.getGui().getModularUIGui().setHoverTooltip(tips, ItemStack.EMPTY, null, null);
    }
    public void click(double x, double y) {
        for (var c : cells) if (c.action > 0 && c.hit(x - panel.getPositionX(), y - panel.getPositionY())) {
            // The tab strip never moves. Other hit areas belong only to the last rendered frame.
            if (panel.frame() != previous && !(c.button && c.action >= BATCH && c.action <= RECENT)) return;
            panel.request(c.action);
            return;
        }
    }
}
