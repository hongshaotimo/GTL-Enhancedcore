package com.gtl.enhancedcore.common.performance;

import java.util.function.Predicate;

/** A resumable traversal in GTLCore's configured (possibly grouped) slice order. */
final class TerminalBuildCursor<T> {
    private final T[][][] cells;
    private final int[] order;
    private final Predicate<T> ignored;
    private final int width, height;
    private T[] emptyRow;
    private int x, y, z;

    TerminalBuildCursor(T[][][] cells, int[] order, Predicate<T> ignored) {
        this.cells = cells;
        this.order = order;
        this.ignored = ignored;
        height = cells[0].length;
        width = cells[0][0].length;
    }

    int x() { return x; }
    int y() { return y; }
    int z() { return z; }
    boolean done() { return z == order.length; }
    long visited() { return ((long) z * height + y) * width + x; }
    long volume() { return (long) order.length * height * width; }

    /** Skip at most one row per step. A returned cell is consumed only by advance(). */
    T seek() {
        T[] row = cells[order[z]][y];
        if (row != emptyRow) {
            int start = x;
            while (x < width) {
                T cell = row[x];
                if (!ignored.test(cell)) return cell;
                // Only skip a run after its immutable pattern rule was rejected.
                // A matching cell must stay pending until the caller advances it.
                do { x++; } while (x < width && row[x] == cell);
            }
            if (start == 0) emptyRow = row;
        }
        nextRow();
        return null;
    }

    void advance() {
        if (++x == width) nextRow();
    }

    private void nextRow() {
        x = 0;
        if (++y == height) {
            y = 0;
            z++;
        }
    }
}
