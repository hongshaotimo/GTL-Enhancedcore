package com.gtl.enhancedcore.client.config;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.util.TooltipPolicy;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/** Presentation only, for this mod's built-in machine catalogs. The original recipe
 * components, order, groups and localized heading come from MachineTooltips. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class RecipeTooltipColumns {
    private static final String RULER = " ".repeat(64);

    private RecipeTooltipColumns() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void tooltip(RenderTooltipEvent.GatherComponents event) {
        if (event.getItemStack().isEmpty() || event.getScreenWidth() <= 64) return;
        var id = ForgeRegistries.ITEMS.getKey(event.getItemStack().getItem());
        if (id == null) return;
        boolean ownItem = GTLEnhancedcore.MOD_ID.equals(id.getNamespace());
        // A few GT items also carry our translated instructions. Limit their
        // width only while those lines are present. Keep their native catalog.
        if (!ownItem && !hasOurInstructions(event.getTooltipElements())) return;
        // Leave room for the cursor and the outer border. Forge's default 4 px
        // margin can put the entire tooltip on the other side of the viewport.
        var mc = Minecraft.getInstance();
        if (!mc.isSameThread() || mc.font == null || mc.getWindow().getScreenWidth() <= 0) return;
        int screen = event.getScreenWidth();
        int mouse = Math.clamp((int) (mc.mouseHandler.xpos() * screen / mc.getWindow().getScreenWidth()), 0, screen);
        // Forge offsets the tooltip by 12 px to the right and 16 to the left.
        // Reserve 8 more for the border and gutter on each side.
        int available = Math.max(60, Math.max(mouse - 24, screen - mouse - 20));
        if (event.getMaxWidth() > 0) available = Math.min(available, event.getMaxWidth());
        event.setMaxWidth(available);
        balance(event.getTooltipElements(), available, mc.font);
        if (ownItem) align(event.getTooltipElements(), available);
    }

    private static boolean hasOurInstructions(List<Either<FormattedText, TooltipComponent>> lines) {
        for (var element : lines) {
            if (element.left().orElse(null) instanceof Component line
                    && line.getContents() instanceof TranslatableContents text) {
                String key = text.getKey();
                if (TooltipPolicy.isTooltipKey(key)) return true;
            }
        }
        return false;
    }

    // Split a long instruction at a clause boundary when both halves can fit.
    // Keep complex components and third-party lines intact for Forge to wrap.
    private static void balance(List<Either<FormattedText, TooltipComponent>> lines, int available, Font font) {
        for (int i = lines.size() - 1; i > 0; i--) {
            if (!(lines.get(i).left().orElse(null) instanceof Component row) || !row.getSiblings().isEmpty()
                    || !(row.getContents() instanceof TranslatableContents tr)) continue;
            String key = tr.getKey();
            if (!(TooltipPolicy.isTooltipKey(key) || key.startsWith("gui.gtl_enhancedcore.ore_center.tip.")
                    || key.equals("gui.gtl_enhancedcore.ore_center.binding"))
                    || TooltipPolicy.RECIPE_HEADER.equals(key) || !simple(tr.getArgs())) continue;
            int width = font.width(row);
            if (width <= available || width > 2 * available) continue;
            String text = row.getString();
            int cut = breakPoint(text);
            if (cut < 0) continue;
            var head = Component.literal(text.substring(0, cut)).setStyle(row.getStyle());
            var tail = Component.literal(text.substring(cut).stripLeading()).setStyle(row.getStyle());
            int right = font.width(tail);
            if (right <= 0 || right > available || font.width(head) > available) continue;
            lines.set(i, Either.left(head));
            lines.add(i + 1, Either.left(tail));
        }
    }

    private static boolean simple(Object[] args) {
        for (Object arg : args) if (!(arg instanceof String || arg instanceof Number)) return false;
        return true;
    }

    private static int breakPoint(String text) {
        int best = -1;
        int distance = text.length();
        boolean styled = false;
        for (int i = 0; i < text.length() - 1; i++) {
            char c = text.charAt(i);
            if (c == '\u00a7') {
                styled = Character.toLowerCase(text.charAt(++i)) != 'r';
                continue;
            }
            if (styled) continue;
            boolean english = ",.;".indexOf(c) >= 0 && text.charAt(i + 1) == ' ';
            if (!english && "，。；".indexOf(c) < 0) continue;
            int d = Math.abs(2 * (i + 1) - text.length());
            if (d < distance) {
                distance = d;
                best = i + 1;
            }
        }
        return best;
    }

    private static void align(List<Either<FormattedText, TooltipComponent>> lines, int available) {
        // Edit only the ephemeral rendering list. Keep the original translatable
        // components intact for JEI indexing, narration and other subscribers.
        int start = 0;
        while (start < lines.size() && names(lines.get(start)) == null) start++;
        int end = start;
        while (end < lines.size() && names(lines.get(end)) != null) end++;
        if (start == end) return;
        var mc = Minecraft.getInstance();
        if (!mc.isSameThread() || mc.font == null) return;
        var font = mc.font;
        if (end - start == 1 && font.width(lines.get(start).left().orElseThrow()) <= available) return;
        // Modern UI uses fractional advances. Rounding a single space before
        // multiplying it by a long indent makes continuation rows drift left.
        int ruler = font.width(RULER);
        if (ruler <= 0) return;
        int space = (ruler + RULER.length() - 1) / RULER.length();
        int prefix = font.width(Component.translatable(TooltipPolicy.RECIPE_HEADER, Component.empty()));
        int perLine = TooltipPolicy.RECIPES_PER_LINE;
        var cells = new Component[(end - start) * perLine];
        int[] measured = new int[cells.length];
        int used = 0;
        var style = ((Component) lines.get(start).left().orElseThrow()).getStyle();
        var groupStyle = names(lines.get(start)).getStyle();
        for (int i = start; i < end; i++) {
            var row = (Component) lines.get(i).left().orElseThrow();
            var group = names(lines.get(i));
            var parts = group.getSiblings();
            if (!row.getStyle().equals(style) || !group.getStyle().equals(groupStyle)
                    || parts.isEmpty() || parts.size() % 2 == 0 || parts.size() > 2 * perLine - 1) return;
            for (int j = 0; j < parts.size(); j++) {
                var part = parts.get(j);
                if ((j & 1) != 0) {
                    if (!(part.getContents() instanceof TranslatableContents text)
                            || !TooltipPolicy.RECIPE_SEPARATOR.equals(text.getKey()) || !part.getString().isBlank()) return;
                } else {
                    cells[used] = part;
                    measured[used++] = font.width(part);
                }
            }
        }

        // Reflow complete names before Forge wraps the text. A name that
        // exceeds a whole column even on its own can still wrap naturally.
        int columns = Math.min(perLine, used);
        int[] widths = new int[perLine];
        int extent;
        while (true) {
            java.util.Arrays.fill(widths, 0);
            for (int i = 0; i < used; i++) {
                int column = i % columns;
                widths[column] = Math.max(widths[column], measured[i]);
            }
            extent = 0;
            for (int width : widths) extent += width;
            if (columns == 1 || extent + columns * space <= available) break;
            columns--;
        }
        // The formatted heading can be wider than its empty translation. On tight
        // rows, give the heading its own line rather than splitting a recipe name.
        boolean separate = prefix > available / 4 || prefix + extent + 2 * columns * space > available;
        int indent = separate ? 0 : prefix;
        int gap = columns == 1 ? 0 : Math.min(2 * space, (available - indent - extent - space) / (columns - 1));
        lines.subList(start, end).clear();
        int next = start;
        if (separate) {
            var header = Component.translatable(TooltipPolicy.RECIPE_HEADER, Component.empty());
            lines.add(next++, Either.left(header.withStyle(style)));
        }
        for (int i = 0; i < used; i += columns) {
            var line = Component.empty().setStyle(groupStyle);
            if (i != 0 && indent > 0) pad(line, ruler, indent);
            int target = indent;
            for (int j = 0; j < columns && i + j < used; j++) {
                if (j != 0) pad(line, ruler, target - (i == 0 ? indent : 0) - font.width(line));
                line.append(cells[i + j]);
                target += widths[j] + gap;
            }
            var formatted = i == 0 && !separate ? Component.translatable(TooltipPolicy.RECIPE_HEADER, line) : line;
            lines.add(next++, Either.left(formatted.withStyle(style)));
        }
    }

    private static void pad(MutableComponent row, int ruler, int width) {
        int count = Math.clamp((width * RULER.length() + ruler / 2) / ruler, 1, 256);
        row.append(" ".repeat(count));
    }

    private static Component names(Either<FormattedText, TooltipComponent> element) {
        if (!(element.left().orElse(null) instanceof Component row)) return null;
        if (!row.getSiblings().isEmpty() || !(row.getContents() instanceof TranslatableContents t)
                || !TooltipPolicy.RECIPE_HEADER.equals(t.getKey())) return null;
        Object[] args = t.getArgs();
        return args.length == 1 && args[0] instanceof Component group && group.getContents() == ComponentContents.EMPTY
                ? group : null;
    }
}
