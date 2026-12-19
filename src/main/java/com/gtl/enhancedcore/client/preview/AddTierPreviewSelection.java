package com.gtl.enhancedcore.client.preview;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.lang.reflect.Field;
import kotlin.ranges.IntRange;
import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;

/** GTLAdditions' per-widget selection, shared by compact and fullscreen. A normal page index
 * cannot distinguish cumulative tiers and delta views; the bytecode field belongs to ADD's mixin. */
public final class AddTierPreviewSelection {
    private AddTierPreviewSelection() {}
    private static final Field SHOWN = locate();

    private static Field locate() {
        try {
            var field=PatternPreviewWidget.class.getDeclaredField("gtladditions$shown");
            if (field.getType()!=IntRange.class || !field.trySetAccessible())
                throw new IllegalStateException("Unexpected ADD tier selection field");
            return field;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            GTLEnhancedcore.LOGGER.warn("Cannot read ADD preview selection; keeping native tier blocks only",ex);
            return null;
        }
    }

    public static IntRange shown(Object widget) {
        if (SHOWN==null) return null;
        try { return (IntRange)SHOWN.get(widget); }
        catch (IllegalAccessException ignored) { return null; }
    }
}
