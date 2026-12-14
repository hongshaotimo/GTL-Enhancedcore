package com.gtl.enhancedcore.client.item;

import com.gtl.enhancedcore.client.item.AstralMesh.Builder;
import com.gtl.enhancedcore.client.item.AstralMesh.Point;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

import static com.gtl.enhancedcore.client.item.AstralMesh.blend;

/** One wing, from the curved primary feathers down to the short vanes around the hinge. */
record AstralWingGeometry(AstralMesh shell, AstralMesh veins, List<Primary> primaries) {
    private static final float[] PRIMARY_STATIONS = {0F, 0.12F, 0.32F, 0.58F, 0.82F, 1F};
    private static final float[] COVERT_STATIONS = {0F, 0.2F, 0.48F, 0.76F, 1F};
    private static final float[] PROFILE = {-1F, -0.42F, 0.34F, 1F};
    private static final float[] WIDTH_PROFILE = {0.23F, 0.61F, 0.9F, 1F, 0.97F, 0.86F, 0.66F, 0.4F, 0F};

    static AstralWingGeometry bake(boolean detailed) {
        var shell = new Builder();
        var veins = new Builder();
        Feather[] primaries = {
                new Feather(1.2F, -0.2F, 0.35F, 56.8F, -28.8F, 8.8F, 7.25F, 7.1F, 0xFF42D4F3),
                new Feather(2.8F, 0.65F, 0.48F, 54.6F, -16.6F, 9.6F, 6.72F, 5.9F, 0xFF4EC2F9),
                new Feather(3.8F, 1.74F, 0.9F, 50.2F, -4.9F, 10.6F, 6.3F, 4.95F, 0xFF64A8F7),
                new Feather(3.9F, 2.72F, 1.38F, 44.1F, 5.84F, 11.55F, 6.0F, 4.2F, 0xFF7B9BFF),
                new Feather(3.55F, 3.62F, 1.92F, 36.3F, 15.6F, 11.7F, 5.53F, 3.22F, 0xFF9290FC),
                new Feather(2.7F, 4.2F, 2.42F, 27.6F, 22.97F, 9.86F, 4.9F, 2.5F, 0xFFA390FF),
                new Feather(1.68F, 4.54F, 2.8F, 18.92F, 27.8F, 7.73F, 4.05F, 1.75F, 0xFFB29FFD),
                new Feather(0.71F, 4.18F, 2.94F, 10.19F, 25.9F, 5.9F, 3.05F, 1.13F, 0xFF9889FC),
                new Feather(0.1F, 3.62F, 2.7F, 4.56F, 21.4F, 4.65F, 2.28F, 0.7F, 0xFF7CA8FF)
        };
        Feather[] coverts = {
                new Feather(0.88F, -0.12F, 1.52F, 30.2F, -17.64F, 9.8F, 3.83F, 3.84F, 0xFF9AF6FF),
                new Feather(0.8F, 0.74F, 1.94F, 28.49F, -9.3F, 10.12F, 3.56F, 3.15F, 0xFF83DFFF),
                new Feather(0.66F, 1.53F, 2.43F, 24.6F, -1.55F, 10.8F, 3.35F, 2.81F, 0xFF83C7FF),
                new Feather(0.48F, 2.25F, 2.75F, 20.42F, 5.15F, 10.68F, 3.1F, 2.28F, 0xFFA3BAFF),
                new Feather(0.16F, 2.98F, 3.02F, 14.55F, 10.68F, 9.22F, 2.64F, 1.63F, 0xFFA8A6FE),
                new Feather(-0.06F, 3.43F, 3.47F, 9.2F, 13.95F, 7.4F, 2.1F, 1.1F, 0xFFAAA4FC),
                new Feather(-0.29F, 3.47F, 3.3F, 4.86F, 13.55F, 6.2F, 1.55F, 0.5F, 0xFF9DAFFF)
        };
        Feather[] vanes = {
                new Feather(0.45F, 0.04F, 2.66F, 13.44F, -7.1F, 6.83F, 2.11F, 1.49F, 0xFFB8FCFF),
                new Feather(0.39F, 0.7F, 3.02F, 12.06F, -2.56F, 7.34F, 1.96F, 0.98F, 0xFF92DFFF),
                new Feather(0.21F, 1.46F, 3.24F, 9.75F, 2.09F, 7.4F, 1.74F, 0.83F, 0xFF9ABCFF),
                new Feather(-0.14F, 2.12F, 3.49F, 6.62F, 5.85F, 6.96F, 1.47F, 0.59F, 0xFFACB9FF)
        };
        List<Primary> moving = new ArrayList<>(primaries.length);
        for (Feather feather : primaries) {
            var primaryShell = new Builder();
            var primaryVeins = new Builder();
            feather.bake(primaryShell, primaryVeins, detailed ? PRIMARY_STATIONS : COVERT_STATIONS, detailed ? 2 : 0);
            moving.add(new Primary(primaryShell.bake(), primaryVeins.bake(),
                    new Point(feather.baseX(), feather.baseY(), feather.baseZ(), feather.tint()),
                    new Point(feather.tipX(), feather.tipY(), feather.tipZ(), feather.tint())));
        }
        for (Feather feather : coverts) feather.bake(shell, veins, COVERT_STATIONS, detailed ? 1 : 0);
        if (detailed) {
            for (Feather feather : vanes) feather.bake(shell, veins, COVERT_STATIONS, 0);
        }
        return new AstralWingGeometry(shell.bake(), veins.bake(), List.copyOf(moving));
    }

    record Primary(AstralMesh shell, AstralMesh veins, Point root, Point tip) {}

    private record Feather(float baseX, float baseY, float baseZ, float tipX, float tipY, float tipZ,
                           float width, float sweep, int tint) {
        void bake(Builder shell, Builder veins, float[] stations, int branches) {
            for (int side : new int[]{-1, 1}) {
                Point[] previous = section(stations[0], side);
                for (int i = 1; i < stations.length; i++) {
                    Point[] next = section(stations[i], side);
                    for (int j = 0; j < PROFILE.length - 1; j++) {
                        strip(shell, side, previous[j], next[j], next[j + 1], previous[j + 1]);
                    }
                    previous = next;
                }
                int spine = blend(tint, 0xFFFFFFFF, 0.64F);
                trace(veins, side, 0.06F, 0.976F, 0.02F, 0.02F, 0.09F, spine, 5);
                for (int i = 0; i < branches; i++) {
                    float start = 0.26F + i * 0.32F;
                    trace(veins, side, start, start + 0.16F, 0.02F, 0.79F, 0.052F, spine, 2);
                }
            }
            Point[] front = section(0F, -1);
            Point[] back = section(0F, 1);
            for (int j = 0; j < PROFILE.length - 1; j++) {
                shell.face(front[j + 1], front[j], back[j], back[j + 1]);
            }
        }

        private Point[] section(float t, int side) {
            Point[] points = new Point[PROFILE.length];
            for (int i = 0; i < points.length; i++) {
                float across = PROFILE[i];
                points[i] = surface(t, across, side, 0F, skinColor(t, across));
            }
            return points;
        }

        private int skinColor(float t, float across) {
            int dark = blend(0xFF172845, tint, 0.25F + t * 0.57F);
            float crest = 1F - Mth.clamp(Math.abs(across - 0.24F) / 0.81F, 0F, 1F);
            int color = blend(dark, 0xFFDAF8FF, crest * (0.32F + 0.43F * t));
            // The pale bevel and indigo trailing pane make the individual curved surfaces readable.
            float bevel = Mth.clamp((across - 0.58F) / 0.32F, 0F, 1F);
            color = blend(color, blend(tint, 0xFFF0FFFF, 0.52F), bevel * (0.76F - 0.29F * t));
            float trailing = Mth.clamp((-across - 0.25F) / 0.75F, 0F, 1F);
            color = blend(color, blend(0xFF464088, tint, 0.45F), trailing * 0.8F);
            color = blend(0xFF183451, color, 0.28F + 0.72F * Mth.clamp(t / 0.20F, 0F, 1F));
            return blend(color, 0xFFDEF8FF, Mth.clamp((t - 0.8F) / 0.20F, 0F, 1F) * 0.89F);
        }

        private void trace(Builder mesh, int side, float start, float end, float from, float to,
                           float halfWidth, int color, int segments) {
            Point left = null;
            Point right = null;
            for (int i = 0; i <= segments; i++) {
                float f = (float) i / segments;
                float t = Mth.lerp(f, start, end);
                float across = Mth.lerp(f * f * (2F - f), from, to);
                float taper = Mth.sin(f * Mth.PI);
                float spread = halfWidth * (0.18F + 0.82F * taper);
                int shaded = blend(color, 0xFFFFFFFF, 0.28F + 0.42F * taper);
                Point nextLeft = surface(t, across - spread, side, 0.36F, shaded);
                Point nextRight = surface(t, across + spread, side, 0.36F, shaded);
                if (i > 0) strip(mesh, side, left, nextLeft, nextRight, right);
                left = nextLeft;
                right = nextRight;
            }
        }

        private Point surface(float t, float across, int side, float lift, int color) {
            float dx = tipX - baseX;
            float dy = tipY - baseY;
            float chord = Mth.sqrt(dx * dx + dy * dy);
            float normalX = dy / chord;
            float normalY = -dx / chord;
            float arc = 4F * t * (1F - t);
            float tangentX = dx + normalX * 4F * sweep * (1F - 2F * t);
            float tangentY = dy + normalY * 4F * sweep * (1F - 2F * t);
            float tangentLength = Mth.sqrt(tangentX * tangentX + tangentY * tangentY);
            float w = sectionWidth(t) * width;
            float offset = across * w * (across < 0F ? 0.65F : 0.48F);
            float bulge = Math.max(0F, 1F - across * across) * (1F + 0.22F * across);
            float twist = across * w * (0.16F - 0.21F * t);
            return new Point(baseX + dx * t + normalX * arc * sweep + tangentY / tangentLength * offset,
                    baseY + dy * t + normalY * arc * sweep - tangentX / tangentLength * offset,
                    Mth.lerp(t, baseZ, tipZ) + arc * width * 0.31F + twist
                            + side * (w * bulge * (side > 0 ? 0.25F : 0.19F) + lift), color);
        }
    }

    private static float sectionWidth(float t) {
        float index = t * (WIDTH_PROFILE.length - 1);
        int last = WIDTH_PROFILE.length - 1;
        int segment = Math.min((int) index, last - 1);
        return Mth.catmullrom(index - segment, WIDTH_PROFILE[Math.max(0, segment - 1)],
                WIDTH_PROFILE[segment], WIDTH_PROFILE[segment + 1], WIDTH_PROFILE[Math.min(last, segment + 2)]);
    }

    private static void strip(Builder mesh, int side, Point a, Point b, Point c, Point d) {
        if (side < 0) mesh.face(a, b, c, d);
        else mesh.face(d, c, b, a);
    }
}
