package com.gtl.enhancedcore.common.item;

/** Preview page geometry and footer bounds shared with the regression checks. */
public final class PatternGeneratorLayout {
    public static final int ROWS = 15, DEFAULT_COLUMNS = 3, MAX_COLUMNS = 10;
    public static final int FOOTER_Y = 214, FOOTER_HEIGHT = 18;
    // JEI's 20px corner controls have a 6px margin; the second left control starts 22px later.
    private static final int LEFT_SAFE = 49, RIGHT_SAFE = 27, BOTTOM_SAFE = 27;

    public record Footer(int x, int width) {}

    public static Footer footer(int x, int width, int panelLeft, int panelTop, int screenWidth, int screenHeight) {
        if (screenWidth < 320 || screenHeight < 240 || panelTop + FOOTER_Y + FOOTER_HEIGHT <= screenHeight - BOTTOM_SAFE)
            return new Footer(x, width);
        int left = Math.max(x, LEFT_SAFE - panelLeft);
        int right = Math.min(x + width, screenWidth - RIGHT_SAFE - panelLeft);
        return right > left ? new Footer(left, right - left) : new Footer(x, width);
    }
    private PatternGeneratorLayout() {}
    public static int columns(int value) { return Math.max(1, Math.min(MAX_COLUMNS, value)); }
    public static int capacity(int columns) { return ROWS * columns(columns); }
    public static int pages(int count, int columns) { return Math.max(1, (Math.max(0, count) + capacity(columns) - 1) / capacity(columns)); }
    public static int page(int value, int count, int columns) { return Math.max(0, Math.min(value, pages(count, columns) - 1)); }
    public static int column(int index) { return index / ROWS; }
    public static int row(int index) { return index % ROWS; }
}
