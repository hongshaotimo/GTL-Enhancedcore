package com.gtl.enhancedcore.client.performance.map;

import dev.ftb.mods.ftbchunks.client.map.ColorsFromRegion;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftblibrary.icon.MutableColor4I;
import dev.ftb.mods.ftblibrary.math.MathUtils;
import java.util.Arrays;

/** Scratch used only while FTB Chunks 2001.3.8 paints a region, never by its GUI or palettes. */
public final class FtbMapRasterScratch {
    private static final int REGION = 512;
    private static final ThreadLocal<int[][][]> BIOME_PLANES = ThreadLocal.withInitial(() -> new int[3][][]);
    private final MutableColor4I pixel = Color4I.WHITE.mutable();

    public Color4I brighten(Color4I base, float amount) {
        return pixel.set(brightness(base.redf(), amount), brightness(base.greenf(), amount),
                brightness(base.bluef(), amount), 255);
    }

    private static int brightness(float channel, float amount) {
        return Math.clamp((int) ((channel + amount) * 255.0f), 0, 255);
    }

    public Color4I tint(Color4I base, Color4I overlay) {
        if (base.isEmpty()) return base;
        if (overlay.isEmpty()) return Color4I.empty();
        int red = overlay.redi(), green = overlay.greeni(), blue = overlay.bluei();
        if (red == 255 && green == 255 && blue == 255) return base;
        int alpha = base.alphai();
        if (alpha == 0) return Color4I.empty();
        double blend = overlay.alphaf();
        return pixel.set((int) MathUtils.lerp(base.redi(), red, blend),
                (int) MathUtils.lerp(base.greeni(), green, blend),
                (int) MathUtils.lerp(base.bluei(), blue, blend), alpha);
    }

    public static int[][] biomePlane(int width, int height, ColorsFromRegion source) {
        int index = source == ColorsFromRegion.FOLIAGE ? 0 : source == ColorsFromRegion.GRASS ? 1
                : source == ColorsFromRegion.WATER ? 2 : -1;
        // The upstream routine completely overwrites the 512-square interior. It only
        // overwrites the halo on sides/corners whose neighbouring region is available.
        int radius = (width - REGION) / 2;
        if (index < 0 || width != height || radius < 0 || radius > 7 || width != REGION + 2 * radius)
            return new int[width][height];
        int[][][] planes = BIOME_PLANES.get();
        int[][] plane = planes[index];
        if (plane == null || plane.length != width) return planes[index] = new int[width][height];
        if (radius == 0) return plane;
        int end = REGION + radius;
        for (int x = 0; x < width; x++) {
            if (x < radius || x >= end) Arrays.fill(plane[x], 0);
            else {
                Arrays.fill(plane[x], 0, radius, 0);
                Arrays.fill(plane[x], end, width, 0);
            }
        }
        return plane;
    }
}
