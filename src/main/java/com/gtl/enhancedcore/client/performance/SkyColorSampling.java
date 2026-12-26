
package com.gtl.enhancedcore.client.performance;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.util.CubicSampler;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Identical 6x6x6 sample positions, callback order and double-precision arithmetic.
 * Accumulate scalar components instead of allocating a scaled vector and a sum per tap.
 * Never cache across frames, positions, weather changes or dimensions. */
public final class SkyColorSampling {
    private SkyColorSampling() {}

    private static final ThreadLocal<Tap> LOCAL = ThreadLocal.withInitial(Tap::new);

    // This scratch is valid for one vanilla interpolation only. Biome lookups
    // and dimension callbacks still run once per tap, including transitions.
    private static final class Tap {
        int depth, rgb;
        Vec3 raw, lit;
        double red, green, blue;
    }

    public static Vec3 rgb(int color, Operation<Vec3> original) {
        Tap tap = LOCAL.get();
        if (tap.depth != 1) return original.call(color);
        if (tap.raw != null && tap.rgb == color) return tap.raw;
        Vec3 raw = original.call(color);
        tap.rgb = color;
        tap.raw = raw != null && raw.getClass() == Vec3.class ? raw : null;
        tap.lit = null;
        return raw;
    }

    public static Vec3 multiply(Vec3 base, double r, double g, double b, Operation<Vec3> original) {
        Tap tap = LOCAL.get();
        if (tap.depth != 1 || base != tap.raw) return original.call(base, r, g, b);
        if (tap.lit != null && same(tap.red, r) && same(tap.green, g) && same(tap.blue, b)) return tap.lit;
        Vec3 result = original.call(base, r, g, b);
        tap.red = r;
        tap.green = g;
        tap.blue = b;
        tap.lit = result != null && result.getClass() == Vec3.class ? result : null;
        return result;
    }

    private static boolean same(double a, double b) {
        return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
    }

    public static Vec3 sample(Vec3 position, CubicSampler.Vec3Fetcher colors, double[] kernel) {
        Tap tap = LOCAL.get();
        tap.depth++;
        try {
            return accumulate(position, colors, kernel);
        } finally {
            tap.depth--;
            tap.lit = null;
            tap.raw = null;
        }
    }

    public static Vec3 accumulate(Vec3 position, CubicSampler.Vec3Fetcher colors, double[] kernel) {
        int ix = Mth.floor(position.x()), iy = Mth.floor(position.y()), iz = Mth.floor(position.z());
        double dx = position.x() - ix, dy = position.y() - iy, dz = position.z() - iz;
        double total = 0, red = 0, green = 0, blue = 0;
        for (int x = 0; x < 6; x++) {
            double wx = Mth.lerp(dx, kernel[x + 1], kernel[x]);
            for (int y = 0; y < 6; y++) {
                double wy = Mth.lerp(dy, kernel[y + 1], kernel[y]);
                for (int z = 0; z < 6; z++) {
                    double wz = Mth.lerp(dz, kernel[z + 1], kernel[z]);
                    double weight = wx * wy * wz;
                    total += weight;
                    Vec3 color = colors.fetch(ix - 2 + x, iy - 2 + y, iz - 2 + z);
                    red += color.x * weight;
                    green += color.y * weight;
                    blue += color.z * weight;
                }
            }
        }
        double scale = 1.0 / total;
        return new Vec3(red * scale, green * scale, blue * scale);
    }
}
