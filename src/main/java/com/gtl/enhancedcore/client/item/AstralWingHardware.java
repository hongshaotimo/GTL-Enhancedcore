package com.gtl.enhancedcore.client.item;

import com.gtl.enhancedcore.client.item.AstralMesh.Builder;
import com.gtl.enhancedcore.client.item.AstralMesh.Point;
import net.minecraft.util.Mth;

import static com.gtl.enhancedcore.client.item.AstralMesh.blend;

/** Back-mounted frame with two hinge drums, an inset lens and a segmented emitter ring. */
record AstralWingHardware(AstralMesh chassis, AstralMesh lights, AstralMesh rotor) {
    static final float PIVOT_X = 2.38F;
    static final float PIVOT_Y = 3.38F;
    static final float PIVOT_Z = 4.30F;
    static final float ROTOR_Y = 4.85F;
    static final float ROTOR_Z = 5.11F;

    private static final int CARBON = 0xFF172136;
    private static final int CERAMIC = 0xFFB0C9E8;
    private static final int STEEL = 0xFF476184;
    private static final int CYAN = 0xFF79EFFF;
    private static final int VIOLET = 0xFFAB90FF;

    static AstralWingHardware bake() {
        var chassis = new Builder();
        var lights = new Builder();
        var rotor = new Builder();
        // The first ring sits inside the jacket so the carrier stays attached on both player rigs.
        float[] frame = {0, 0.8F, 2.1F, 1.25F, 3.25F, 2.7F, 3.19F, 4.45F, 2.05F, 6.5F,
                1.24F, 8.72F, 0, 9.95F, -1.24F, 8.72F, -2.05F, 6.5F, -3.19F, 4.45F,
                -3.25F, 2.7F, -2.1F, 1.25F};
        panel(chassis, frame, 4.9F, 2.08F, 3.9F, 0.88F, CARBON, STEEL);
        panel(chassis, new float[]{0, 1.45F, 1.15F, 2.3F, 0.73F, 3.06F, 0, 3.36F, -0.73F, 3.06F,
                -1.15F, 2.3F}, 2.38F, 3.83F, 4.28F, 0.72F, STEEL, CERAMIC);

        for (int side = -1; side <= 1; side += 2) {
            float[] cover = {side * 1.65F, 1.4F, side * 2.96F, 2.45F, side * 3.24F, 3.62F,
                    side * 2.62F, 4.57F, side * 1.66F, 3.98F, side * 1.37F, 2.19F};
            if (side < 0) reverseWinding(cover);
            panel(chassis, cover, 3.1F, 3.46F, 4.12F, 0.82F, STEEL, CERAMIC);
            bearing(chassis, lights, side * PIVOT_X, PIVOT_Y);
            Point tip = new Point(side * 0.22F, 9.08F, 3.99F, VIOLET);
            Point elbow = new Point(side * 1.03F, 7.63F, 4.02F, CYAN);
            Point root = new Point(side * 1.44F, 5.73F, 4.02F, CYAN);
            rail(lights, root, elbow, 0.10F);
            rail(lights, elbow, tip, 0.077F);
        }

        Point[] bezel = circle(0F, ROTOR_Y, 3.80F, 1.54F, 1.66F, 24, CARBON);
        Point[] lip = circle(0F, ROTOR_Y, 4.68F, 1.30F, 1.42F, 24, CERAMIC);
        Point[] glass = circle(0F, ROTOR_Y, 4.56F, 1.01F, 1.12F, 24, STEEL);
        rim(chassis, bezel, lip);
        rim(chassis, lip, glass);
        cap(chassis, glass, new Point(0F, ROTOR_Y, 4.52F, 0xFF132C52));
        lens(lights);

        // A broken ring gives the reactor a visible point of rotation while hovering.
        for (int arc = 0; arc < 5; arc++) {
            float start = (float) arc / 5F * Mth.TWO_PI;
            for (int i = 0; i < 6; i++) {
                float a = start + i * 0.132F;
                float b = a + 0.132F;
                int edge = blend(CYAN, VIOLET, arc / 4F);
                rotor.face(polar(0F, 0F, 0F, 1.88F, 1.88F, a, edge & 0xC4FFFFFF),
                        polar(0F, 0F, 0F, 1.88F, 1.88F, b, edge & 0xC4FFFFFF),
                        polar(0F, 0F, 0F, 1.76F, 1.76F, b, 0x937BC5FF),
                        polar(0F, 0F, 0F, 1.76F, 1.76F, a, 0x937BC5FF));
            }
        }
        return new AstralWingHardware(chassis.bake(), lights.bake(), rotor.bake());
    }

    private static void bearing(Builder chassis, Builder lights, float x, float y) {
        Point[] footprint = circle(x, y, 3.39F, 0.96F, 0.96F, 16, CARBON);
        Point[] shoulder = circle(x, y, 4.53F, 0.91F, 0.91F, 16, STEEL);
        Point[] collar = circle(x, y, 4.83F, 0.66F, 0.66F, 16, CERAMIC);
        Point[] well = circle(x, y, 4.94F, 0.47F, 0.47F, 16, CARBON);
        rim(chassis, footprint, shoulder);
        rim(chassis, shoulder, collar);
        rim(chassis, collar, well);
        cap(chassis, well, new Point(x, y, 4.97F, CARBON));
        Point[] lamp = circle(x, y, 5.015F, 0.31F, 0.31F, 8, 0xA548B8F6);
        cap(lights, lamp, new Point(x, y, 5.06F, 0xFFF1FFFF));
    }

    private static void lens(Builder lights) {
        int[] colors = {0xEF64F2FF, 0xD945B4FF, 0xBE9A83FD, 0xBD765FFF, 0xEA6AC7FF, 0xEF92F4FF};
        float[] cut = {0F, -1.06F, 0.72F, -0.54F, 0.72F, 0.41F, 0F, 1.05F, -0.72F, 0.41F, -0.72F, -0.54F};
        Point[] face = new Point[colors.length];
        for (int i = 0; i < face.length; i++) {
            face[i] = new Point(cut[i * 2], ROTOR_Y + cut[i * 2 + 1], 4.70F, colors[i]);
        }
        cap(lights, face, new Point(-0.10F, ROTOR_Y - 0.12F, 4.97F, 0xFFF4FFFF));
    }

    private static void panel(Builder mesh, float[] outline, float centerY, float rear, float front, float inset,
                              int base, int top) {
        int n = outline.length / 2;
        Point[] back = new Point[n];
        Point[] bevel = new Point[n];
        Point[] face = new Point[n];
        float centerX = 0F;
        for (int i = 0; i < n; i++) centerX += outline[i * 2];
        centerX /= n;
        for (int i = 0; i < n; i++) {
            float x = outline[i * 2];
            float y = outline[i * 2 + 1];
            back[i] = new Point(x, y, rear, base);
            bevel[i] = new Point(x, y, Mth.lerp(0.67F, rear, front), blend(base, top, 0.34F));
            face[i] = new Point(Mth.lerp(inset, centerX, x), Mth.lerp(inset, centerY, y), front, top);
        }
        rim(mesh, back, bevel);
        rim(mesh, bevel, face);
        cap(mesh, face, new Point(centerX, centerY, front + 0.035F, blend(base, top, 0.6F)));
    }

    private static void reverseWinding(float[] outline) {
        for (int i = 0, j = outline.length - 2; i < j; i += 2, j -= 2) {
            float x = outline[i];
            float y = outline[i + 1];
            outline[i] = outline[j];
            outline[i + 1] = outline[j + 1];
            outline[j] = x;
            outline[j + 1] = y;
        }
    }

    private static Point[] circle(float x, float y, float z, float radiusX, float radiusY, int count, int color) {
        Point[] ring = new Point[count];
        for (int i = 0; i < count; i++) {
            ring[i] = polar(x, y, z, radiusX, radiusY, i * Mth.TWO_PI / count, color);
        }
        return ring;
    }

    private static Point polar(float x, float y, float z, float radiusX, float radiusY, float angle, int color) {
        return new Point(x + radiusX * Mth.cos(angle), y + radiusY * Mth.sin(angle), z, color);
    }

    private static void rim(Builder mesh, Point[] outer, Point[] inner) {
        for (int i = 0; i < outer.length; i++) {
            int next = (i + 1) % outer.length;
            mesh.face(outer[i], outer[next], inner[next], inner[i]);
        }
    }

    private static void cap(Builder mesh, Point[] ring, Point center) {
        for (int i = 0; i < ring.length; i++) {
            mesh.triangle(center, ring[i], ring[(i + 1) % ring.length]);
        }
    }

    private static void rail(Builder mesh, Point from, Point to, float width) {
        mesh.face(new Point(from.x() - width, from.y(), from.z(), from.argb()),
                new Point(to.x() - width, to.y(), to.z(), to.argb()),
                new Point(to.x() + width, to.y(), to.z(), to.argb()),
                new Point(from.x() + width, from.y(), from.z(), from.argb()));
    }
}
