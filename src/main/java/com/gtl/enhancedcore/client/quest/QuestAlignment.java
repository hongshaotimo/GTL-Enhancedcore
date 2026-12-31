package com.gtl.enhancedcore.client.quest;

import com.mojang.datafixers.util.Pair;
import dev.ftb.mods.ftbquests.quest.Chapter;
import dev.ftb.mods.ftbquests.quest.ChapterImage;
import dev.ftb.mods.ftbquests.quest.Movable;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/** The anchor of an FTB multi-selection is the minimum X and minimum Y of the group. */
public final class QuestAlignment {
    public interface Editor {
        void enhancedcore$align(QuestAlignment cursor);
    }

    public interface Cursor {
        Pair<Double, Double> enhancedcore$position();
    }

    private final double rawX, rawY;
    private double dx, dy;
    private Movable column, row;
    private boolean moving;

    public QuestAlignment(double x, double y, double stride) {
        rawX = x;
        rawY = y;
        // About three GUI pixels, with a limit at both ends of the zoom range.
        dx = dy = Math.clamp(3.0 / stride, .055, .16);
    }

    public void align(Chapter chapter, List<Movable> selection, boolean moving) {
        this.moving = moving;
        // Include the starting row/column: it should be easy to move in just one direction.
        for (var quest : chapter.getQuests()) consider(quest);
        for (var link : chapter.getQuestLinks()) consider(link);
        if (moving && !selection.isEmpty() && selection.getFirst() instanceof ChapterImage) {
            for (var image : chapter.getImages()) consider(image);
        }
    }

    private void consider(Movable object) {
        double x = Math.abs(object.getX() - rawX), y = Math.abs(object.getY() - rawY);
        if (y <= 6 && (x < dx || x == dx && column != null && y < Math.abs(column.getY() - rawY))) {
            column = object;
            dx = x;
        }
        if (x <= 6 && (y < dy || y == dy && row != null && x < Math.abs(row.getX() - rawX))) {
            row = object;
            dy = y;
        }
    }

    public double x() {
        return column == null ? Math.round(rawX * 100) / 100d : column.getX();
    }

    public double y() {
        return row == null ? Math.round(rawY * 100) / 100d : row.getY();
    }

    public void guides(GuiGraphics gui, int mouseX, int mouseY, double stride, double size) {
        if (!moving) return;
        int cx = mouseX + (int) Math.round((x() - rawX) * stride);
        int cy = mouseY + (int) Math.round((y() - rawY) * stride);
        int gap = (int) Math.ceil(size * .55);
        if (column != null) {
            int target = cy + (int) Math.round((column.getY() - y()) * stride);
            int lo = Math.min(target, cy) + gap, hi = Math.max(target, cy) - gap;
            if (hi > lo) gui.fill(cx, lo, cx + 1, hi, 0xA6FFEAC0);
        }
        if (row != null) {
            int target = cx + (int) Math.round((row.getX() - x()) * stride);
            int lo = Math.min(target, cx) + gap, hi = Math.max(target, cx) - gap;
            if (hi > lo) gui.fill(lo, cy, hi, cy + 1, 0xA6FFEAC0);
        }
    }
}
