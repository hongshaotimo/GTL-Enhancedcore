package com.gtl.enhancedcore.client.sky;

import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static java.lang.Math.*;

/**
 * Local coordinates for an armillary port, a segmented skyway and the traffic lanes.
 * One indexed batch per moving assembly. Metres here are artistic distances, not block positions.
 */
final class OrbitalDocks {
    static final int STRIDE = 14;
    // Material groups: armoured pearl, titanium, recess, brass, solar cell, observation windows.
    static final int IVORY = 0, TITAN = 1, DARK = 2, GOLD = 3, SAIL = 4, GLASS = 5, BLUE = 6, AMBER = 7, WHITE = 8,
                             RED = 9, CORONA = 10, BEACON = 11, EXHAUST = 12, GLINT = 13, FILAMENT = 14;
    static final Vector3f X = v(1, 0, 0), Y = v(0, 1, 0), Z = v(0, 0, 1), O = v(0, 0, 0);
    static final Vector3f HARBOUR = v(-355, 436, 914);
    static final Vector3f PIVOT = v(.113, 1, .102).normalize();
    private static final Vector3f A = v(1, -.113, 0).normalize(), B = A.cross(PIVOT, new Vector3f());
    static final int IMPACTORS = -1, FIXED = 0, WHEEL = 1, COUNTER = 2, TRANSIT = 3, CONVOY = 4, SCOUT = 5, SATELLITE = 6, TENDER = 7,
                     GANTRY = 8, DISTRICT = 8, DEFENSE = 12, ACTIVITY = 16;
    record Batch(int first, int size, int motion, int stage, boolean glow) {}
    record Scene(float[] data, List<Batch> batches, Vector3f leftContact, Vector3f rightContact) {}
    private float[] buf = new float[STRIDE * 1024];
    private int end, first;
    private final List<Batch> batches = new ArrayList<>();
    private int matStage;
    float ID;
    final int quality;
    private OrbitalDocks(int quality) { this.quality = quality; }
    static Scene bake(int quality) {
        var dock = new OrbitalDocks(quality);
        dock.ring();
        dock.gantries();
        dock.station();
        dock.satellites();
        dock.traffic();
        dock.activities();
        new OrbitalCivilizations(dock).bake();
        new OrbitalDefense(dock).bake();
        var impact = new OrbitalImpactors(dock).bake();
        return new Scene(Arrays.copyOf(dock.buf, dock.end), List.copyOf(dock.batches), impact[0], impact[1]);
    }

    void seal(int motion, int stage, boolean glow) {
        int count = end / (STRIDE * 4);
        if (count > first) batches.add(new Batch(first * 6, (count - first) * 6, motion, stage, glow));
        first = count;
        matStage = 0;
        ID = 0;
    }

    static Vector3f v(double x, double y, double z) { return new Vector3f((float) x, (float) y, (float) z); }
    static Vector3f mul(Vector3f a, double k) { return new Vector3f(a).mul((float) k); }
    static Vector3f off(Vector3f p, Vector3f a, double k) { return new Vector3f(p).fma((float) k, a); }
    static Vector3f axes(Vector3f a, double i, Vector3f b, double j) { return mul(a, i).fma((float) j, b); }
    void vertex(Vector3f p, Vector3f n, double u, double v, int m, float tag, double width, double height) {
        int i = end;
        if (i + STRIDE > buf.length) buf = Arrays.copyOf(buf, buf.length * 2);
        buf[i++] = p.x;
        buf[i++] = p.y;
        buf[i++] = p.z;
        buf[i++] = n.x;
        buf[i++] = n.y;
        buf[i++] = n.z;
        buf[i++] = (float) u;
        buf[i++] = (float) v;
        buf[i++] = m;
        buf[i++] = tag;
        buf[i++] = ID;
        buf[i++] = matStage;
        buf[i++] = (float) width;
        buf[i++] = (float) height;
        end = i;
    }

    void face(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int m) {
        Vector3f x = new Vector3f(b).sub(a), y = new Vector3f(d).sub(a);
        Vector3f n = x.cross(y, new Vector3f()).normalize();
        float tag = (float) ((end / (4 * STRIDE) * .618033989) % 1.);
        double u = max(.5, x.length() * .22), v = max(.5, y.length() * .22);
        vertex(a, n, 0, 0, m, tag, u, v);
        vertex(b, n, u, 0, m, tag, u, v);
        vertex(c, n, u, v, m, tag, u, v);
        vertex(d, n, 0, v, m, tag, u, v);
    }

    private void side(Vector3f p, Vector3f u, Vector3f v, int m) {
        Vector3f a = new Vector3f(p).sub(u).sub(v);
        face(a, off(a, u, 2), new Vector3f(p).add(u).add(v), off(a, v, 2), m);
    }

    private void pair(Vector3f p, Vector3f x, Vector3f y, Vector3f z, int m) {
        side(new Vector3f(p).add(z), x, y, m);
        side(new Vector3f(p).sub(z), y, x, m);
    }

    void box(Vector3f p, Vector3f x, Vector3f y, Vector3f z, int m) {
        if (x.cross(y, new Vector3f()).dot(z) < 0) z = new Vector3f(z).negate();
        pair(p, x, y, z, m);
        pair(p, y, z, x, m);
        pair(p, z, x, y, m);
    }

    void beam(Vector3f a, Vector3f b, double r, int m) {
        Vector3f z = new Vector3f(b).sub(a).mul(.5f);
        Vector3f x = new Vector3f(z).cross(abs(z.y) < .9 * z.length() ? Y : X).normalize((float) r);
        Vector3f y = z.cross(x, new Vector3f()).normalize((float) r);
        box(new Vector3f(a).add(z), x, y, z, m);
    }
    // Additive sprites use local tangent axes, never fixed screen coordinates.
    void flare(Vector3f p, double size, double wide, int m) {
        for (int i = 0; i < 4; i++)
            vertex(p, v(size, wide, 0), i == 1 || i == 2 ? 1 : -1, i > 1 ? 1 : -1, m,
                    (float) ((end / (4 * STRIDE) * .41) % 1), 1, 1);
    }

    // Additive filaments follow a 3-D curve. The GPU widens each joint perpendicular to
    // the view and the local tangent. Shared joints keep the luminous core continuous.
    void filament(Vector3f[] path, float width, float strand) {
        Vector3f previous = null;
        for (int i = 0; i < path.length; i++) {
            Vector3f tangent = new Vector3f(path[min(i+1,path.length-1)]).sub(path[max(0,i-1)]).normalize();
            if (i > 0) {
                float a = (i-1f)/(path.length-1), b = i/(path.length-1f);
                vertex(path[i-1],previous,a,-1,FILAMENT,strand,width,1);
                vertex(path[i],tangent,b,-1,FILAMENT,strand,width,1);
                vertex(path[i],tangent,b,1,FILAMENT,strand,width,1);
                vertex(path[i-1],previous,a,1,FILAMENT,strand,width,1);
            }
            previous = tangent;
        }
    }

    private static Vector3f arch(double a) {
        return v(1550 * sin(a), 2460 * cos(a) - 956 + 160 * sin(a), 700 * cos(a) + 350);
    }

    private static Vector3f tangent(double a) {
        return v(1550 * cos(a), -2460 * sin(a) + 160 * cos(a), -700 * sin(a)).normalize();
    }

    private static final Vector3f CROSS = v(-.0294, .2846, -1.).normalize();
    private static Vector3f crown(double a) { return tangent(a).cross(CROSS, new Vector3f()).normalize(); }
    private static Vector3f rail(double a, double y, double z) { return off(off(arch(a), crown(a), y), CROSS, z); }
    private void band(double a, double b, double y, double z, double w, double h, int m) {
        Vector3f p = rail(a, y, z), q = rail(b, y, z);
        Vector3f u = new Vector3f(q).sub(p).mul(.5f);
        box(new Vector3f(p).add(u), u, mul(crown((a + b) * .5), h), mul(CROSS, w), m);
    }
    // Asymmetric industrial islands, suspended refineries and outer maintenance routes.
    private void skyline(double a, int district) {
        // A skyline follows the sunward edge of each harbour, perpendicular to the arch.
        // Stepped setbacks and radial tethers keep the outline readable from the ground.
        double size = district == 0 ? 1.25 : (district % 2 == 0 ? .7 : .94);
        Vector3f f = tangent(a), h = crown(a);
        for (int j = -4; j <= 4; j++) {
            double at = a + j * .0104;
            double height = size * (j == 0 ? 112 : (32 + floorMod(j * 17 + district * 23, 54)) * (1. - .077 * abs(j)));
            double pad = 81.;
            double foot = 5 + (j % 2 == 0 ? 1.35 : 0);
            int trim = j == 0 ? GOLD : IVORY;
            box(rail(at, -6, pad), mul(f, 7.8), mul(h, 11), mul(CROSS, 9), TITAN);
            box(rail(at, -6, pad + height * .35), mul(f, foot), mul(h, 10), mul(CROSS, height * .35), trim);
            box(rail(at, -6, pad + height * .79), mul(f, foot * .68), mul(h, 7.5), mul(CROSS, height * .21), TITAN);
            box(rail(at, -6, pad + height * .8), mul(f, foot * .77), mul(h, 7.8), mul(CROSS, 1.36), j == 0 ? BLUE : AMBER);
            beam(rail(at, -16.2, pad + height * .13), rail(at, -16.2, pad + height * .67), 1.13, j % 2 == 0 ? GLASS : DARK);
            if (quality > 0) {
                beam(rail(at, -6, pad + height), rail(at, -6, pad + height * 1.21), .71, IVORY);
                if (j == 0)
                    for (int side = -1; side <= 1; side += 2) {
                        beam(rail(at, -6, pad + height * .75), rail(at + .074 * side, -4, 86), 1.2, GOLD);
                        beam(rail(at, -6, pad + height * .52), rail(at + .092 * side, -4, 86), .92, TITAN);
                    }
                for (int k = 0; k < 3; k++)
                    box(rail(at, -6, pad + height * (.22 + .196 * k)), mul(f, foot + .44), mul(h, 10.37), mul(CROSS, 1.41),
                            DARK);
            }
        }
        beam(rail(a, -6, 81 + 112 * size), rail(a, -6, 81 + 112 * size + 35), 1.52, IVORY);
        beam(rail(a, -6, 81 + 112 * size + 33), rail(a, -6, 81 + 112 * size + 39), 1.68, AMBER);
    }

    private void island(double a, int id) {
        Vector3f f = tangent(a), h = crown(a), s = CROSS;
        double baseHeight = 18;
        double offset = id == 0 ? 0 : 13;
        for (int j = -2; j <= 2; j++) {
            double at = a + j * .017;
            double wing = 78 - abs(j) * 13;
            double top = baseHeight + 7 - abs(j) * 4;
            band(at - .0083, at + .0083, top, offset, wing, 6, IVORY);
            band(at - .0085, at + .0085, top - 6, offset, wing + 2, 4, DARK);
            band(at - .0086, at + .0086, top - 6, offset + wing + 1, 2, 2, AMBER);
            band(at - .0083, at + .0083, -top, offset, wing, 5, j == 0 ? GOLD : TITAN);
            band(at - .0083, at + .0083, -top - 6, offset, wing * .74, 1.4, GLASS);
            for (int k = 0; k < 4; k++) {
                int roll = floorMod((id + 13) * 37 + (k + 7) * 53 + 17 * j + 47 * j * k, 71);
                double rise = (k == 1 && j == 0 ? 125 : roll * .93 + 12) * (1. - abs(j) * .19);
                double z = offset + wing * (k - 1.5) * .42;
                int paint = roll % 3 == 0 ? GOLD : roll % 3 == 2 ? TITAN : IVORY;
                double half = 4.1 + (roll % 5);
                double foot = top + 4.;
                box(rail(at, foot + rise * .5, z), mul(f, half), mul(h, .5 * rise), mul(s, 7.9), paint);
                box(rail(at, foot + rise * .87, z), mul(f, half + .53), mul(h, 3), mul(s, 8.4), DARK);
                box(rail(at, foot + rise * .87 + 1, z), mul(f, half + .67), mul(h, 1.35), mul(s, 8.6),
                        roll % 2 == 1 ? AMBER : BLUE);
                if (quality > 0 || rise > 72) {
                    beam(rail(at, foot + rise, z), rail(at, foot + rise * 1.34, z), 1.1, IVORY);
                    box(rail(at, foot + rise * .42, z + 8.4), mul(f, 1.1), mul(h, .36 * rise), mul(s, .8), GLASS);
                }
            }
            if (abs(j) == 2) continue;
            double keel = 55 - 10 * abs(j);
            box(rail(at, -keel, offset), mul(f, 11), mul(h, keel - 28), mul(s, 19), IVORY);
            box(rail(at, -keel * 1.4, offset), mul(f, 12), mul(h, 5), mul(s, 20), GOLD);
            box(rail(at, -keel * 1.4, offset), mul(f, 12.1), mul(h, 2), mul(s, 20.2), BLUE);
            beam(rail(at, -keel, offset), rail(at, -keel * 2.4, offset), .97, TITAN);
            for (int k = -1; k <= 1; k += 2)
                beam(rail(at, -top, offset + k * wing), rail(at, -keel * 1.35, offset), 2.5, GOLD);
        }
        for (int k = -1; k <= 1; k += 2) {
            double end = a + k * .064;
            beam(rail(a, 117, 0), rail(end, 23, 0), 1.51, GOLD);
            beam(rail(a, 94, 0), rail(end, 18, 26), 1.42, IVORY);
        }
    }

    private void ring() {
        int count = quality == 0 ? 72 : 120;
        double da = 2.39 / count;
        for (int i = 0; i < count; i++) {
            double a = da * (i - count / 2.), b = a + da, m = (a + b) * .5;
            matStage = abs(m) < .32 ? 4 : abs(m) < .71 ? 5 : 6;
            int n = i % 12;
            band(a - .0002, b + .0002, 0, 0, 21, 12, DARK);
            band(a + .00043, b - .00043, -9, 0, 23, 6, n % 3 == 0 ? TITAN : IVORY);
            band(a + .00044, b - .00044, 7, 0, 22, 5, n % 3 == 2 ? GOLD : TITAN);
            band(a, b, -1, 21.6, 1.2, 1.6, n % 5 == 0 ? AMBER : GLASS);
            for (int side = -1; side <= 1; side += 2) {
                band(a, b, 2, side * 48, 4, 5, TITAN);
                band(a, b, 5, side * 52, 1.45, 1.35, side == 1 ? BLUE : AMBER);
                beam(rail(a, -1, side * 18), rail(m, 1, side * 48), 2.1, IVORY);
                if (quality > 0) {
                    beam(rail(b, -1, side * 18), rail(m, 1, side * 48), 1.48, GOLD);
                    band(a + .0006, b - .0006, 9, side * 46, 4, 2, IVORY);
                }
            }
            if (quality > 0) {
                band(a + .001, b - .001, -17, 5, 10, 1.7, n % 4 == 0 ? GOLD : DARK);
                band(a + .001, b - .001, -18.5, 4, 6, .72, GLASS);
                band(a + .002, b - .001, 13, 12, 7, 3 + (i * 17 % 5), IVORY);
                if (n % 2 == 0) band(a, b, -3, 67, 1.25, 1.2, GOLD);
                if (n % 2 == 1) band(a, b, -3, 67, 1.25, 1.2, TITAN);
            }
            // Sunward service track, glass promenade, layered lower hangars.
            band(a - .00032, b + .00032, 22, -78, 5, 4, DARK);
            band(a, b, 19, -79, 4, .98, n == 0 || n == 6 ? TITAN : BLUE);
            band(a, b, 27, -78, 3, 1.5, IVORY);
            band(a, b, -4, 88, 3, 1.5, TITAN);
            band(a, b, -6, 88, 3, 1, n == 0 || n == 6 ? DARK : (n % 3 == 0 ? GOLD : AMBER));
            if (quality != 0) {
                band(a, b, 12, -82, 1, 1, GOLD);
                if (n % 3 != 0) {
                    band(a + .00072, b - .00065, -10, -35, 8, 4, n == 2 || n == 7 ? IVORY : TITAN);
                    band(a + .00072, b - .00065, -14, -35, 7, .8, GLASS);
                }
                if (n % 2 == 0) {
                    beam(rail(a, 2, 52), rail(m, -5, 88), 1.22, TITAN);
                    beam(rail(b, 2, 52), rail(m, -5, 88), 1.14, GOLD);
                    beam(rail(m, 6, -48), rail(m, 24, -78), 1.6, IVORY);
                }
            }
            if (quality > 0 && n != 0) {
                int blocks = quality > 1 ? 5 : 3;
                for (int k = 0; k < blocks; k++) {
                    double at = a + da * (k + .5) / blocks;
                    double height = 8 + floorMod(i * i + 7 * i * k + k * 15, 21);
                    double w = quality > 1 ? 2.35 : 3.53;
                    box(rail(at, 2, 51 + height * .5), mul(tangent(at), w), mul(crown(at), 5.5), mul(CROSS, height * .5),
                            k == 0 ? TITAN : IVORY);
                    if (k == 0 && n % 2 == 0) beam(rail(at, 2, 53 + height), rail(at, 2, 64 + height), .79, GOLD);
                }
            }
            if (n == 0 || n == 6) {
                Vector3f f = tangent(m), h = crown(m), s = CROSS;
                int sign = n == 0 ? 1 : -1;
                box(rail(m, 0, 0), mul(f, 7), mul(h, 16), mul(s, 60), GOLD);
                box(rail(m, 1, 0), mul(f, 4), mul(h, 17), mul(s, 61), TITAN);
                box(rail(m, 9, sign * 62), mul(f, 12), mul(h, 12), mul(s, 20), IVORY);
                box(rail(m, 0, sign * 79), mul(f, 14), mul(h, 4), mul(s, 7), DARK);
                box(rail(m, 0, sign * 81), mul(f, 14.2), mul(h, 1.8), mul(s, 7.2), BLUE);
                if (n == 0) {
                    beam(rail(m, 0, 62), rail(m, -39, 94), 3, GOLD);
                    beam(rail(m, 0, 18), rail(m, -39, 94), 2, TITAN);
                    box(rail(m, -44, 94), mul(f, 11), mul(h, 10), mul(s, 13), IVORY);
                    box(rail(m, -55, 94), mul(f, 9), mul(h, 1.3), mul(s, 12), AMBER);
                    beam(rail(m, -43, 94), rail(m, -89, 94), 1.4, TITAN);
                    for (int k = -1; k <= 1; k++) {
                        double ht = 17 + floorMod(13 * i + 7 * k, 31);
                        box(rail(m + k * .007, ht * .5 + 18, sign * 38), mul(f, 3.8), mul(h, ht * .5), mul(s, 6.5),
                                k == 0 ? GOLD : IVORY);
                    }
                }
            }
        }
        for (int j = -2; j <= 2; j++) {
            double a = .056 + j * .411;
            matStage = abs(a) < .32 ? 4 : abs(a) < .71 ? 5 : 6;
            island(a, j);
            skyline(a, j);
        }
        seal(FIXED, 4, false);
        for (int j = -2; j <= 2; j++) {
            double a = .056 + j * .411;
            matStage = abs(a) < .32 ? 4 : abs(a) < .71 ? 5 : 6;
            flare(rail(a, -6, 120 + 112 * (j == 0 ? 1.25 : (j % 2 == 0 ? .7 : .94))), 22, 51, BEACON);
            flare(rail(a, -110, 9), 27, 67, CORONA);
        }
        for (int i = 0; i < count; i += 3) {
            double m = da * (i - count / 2. + .5);
            matStage = abs(m) < .32 ? 4 : abs(m) < .71 ? 5 : 6;
            flare(rail(m, 2, 55), 15, 26, i % 6 == 0 ? BEACON : CORONA);
            if (i % 12 == 0) flare(rail(m, -89, 94), 14, 18, BEACON);
        }
        seal(FIXED, 4, true);
    }

    private static Vector3f radial(double a) { return axes(A, cos(a), B, sin(a)); }
    private static Vector3f node(double r, double y, double a) { return off(off(HARBOUR, radial(a), r), PIVOT, y); }
    private void pod(double a, double r, double y, double length, double height, double width, int m) {
        box(node(r, y, a), mul(radial(a), length * .5), mul(PIVOT, height * .5), mul(radial(a + PI * .5), width * .5), m);
    }

    private void sector(double r, double y, double width, double height, double a, double b, int m) {
        Vector3f p = node(r, y, a), q = node(r, y, b);
        Vector3f u = new Vector3f(q).sub(p).mul(.5f);
        box(new Vector3f(p).add(u), u, mul(PIVOT, height * .5), mul(radial((a + b) / 2), width * .5), m);
    }

    private void torus(double r, double y, double width, double height, int count, int m) {
        for (int i = 0; i < count; i++)
            sector(r, y, width, height, 2 * PI * i / count - .0005, 2 * PI * (i + 1) / count + .0005, m);
    }

    private void drum(double y0, double y1, double r0, double r1, int m) {
        int n = quality == 0 ? 12 : 24;
        for (int i = 0; i < n; i++) {
            double a = 2 * PI * i / n, b = 2 * PI * (i + 1) / n;
            face(node(r0, y0, a), node(r0, y0, b), node(r1, y1, b), node(r1, y1, a), m);
        }
    }

    private void lighthouse() {
        double[] h = {-202, -156, -149, -126, -119, -112, -106, -86, -78, -73, -55, -49, -33, -32, -19, -17, -9, 12, 16, 25,
                26, 40, 46, 59, 67, 78, 82, 90, 101, 109, 116, 123, 133, 168, 184};
        double[] r = {.8, 3, 5, 7, 12, 12, 14, 14, 22, 22, 15, 24, 24, 37, 37, 28, 29, 24, 39, 39, 26, 23, 16, 16, 22, 22,
                17, 17, 9, 9, 8, 5, 5, 2, .7};
        int[] mat = {GOLD, BLUE, TITAN, IVORY, GOLD, DARK, BLUE, TITAN, GOLD, IVORY, TITAN, GLASS, GOLD, IVORY, DARK, GOLD,
                TITAN, DARK, IVORY, GOLD, GLASS, IVORY, BLUE, GOLD, IVORY, GLASS, DARK, IVORY, BLUE, GOLD, TITAN, GLASS,
                IVORY, AMBER};
        for (int i = 0; i < mat.length; i++) drum(h[i], h[i + 1], r[i], r[i + 1], mat[i]);
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i < 8; i++) {
                double t = i * PI / 4 + (s == 1 ? .39 : 0);
                beam(node(23, s * 46, t), node(25, s * 8, t), 1.6, TITAN);
                beam(node(21, s * 47, t), node(12, s * 87, t), 1.8, IVORY);
                if (quality != 0) {
                    pod(t, 17, s * 101, 6, 31, 5, TITAN);
                    pod(t, 17, s * 118, 6.5, 3, 5.5, GOLD);
                    pod(t, 17, s * 131, 1.4, 23, 1.4, IVORY);
                }
            }
        }
        torus(28, -24, 23, 9, 24, GOLD);
        torus(27, 17, 24, 7, 24, IVORY);
    }

    private void station() {
        lighthouse();
        // Three flying buttresses transfer loads from the stationary dock into the main shaft.
        for (int i = 0; i < 3; i++) {
            double t = i * PI * 2 / 3 + .3;
            pod(t, 92, -28, 143, 7, 11, TITAN);
            pod(t, 92, -22, 143, 4, 9, IVORY);
            beam(node(142, -30, t), node(19, -81, t), 1.55, GOLD);
            beam(node(139, -22, t), node(20, 67, t), 1.5, IVORY);
            pod(t, 156, -23, 37, 15, 21, IVORY);
            pod(t, 167, -20, 19, 18, 12, DARK);
            pod(t, 165, -17, 23, 2, 13, AMBER);
            pod(t, 159, -39, 11, 19, 15, TITAN);
            pod(t, 159, -52, 3, 24, 3, GOLD);
        }
        seal(FIXED, 2, false);
        flare(node(0, 180, 0), 17, 38, BEACON);
        flare(node(0, -201, 0), 22, 49, CORONA);
        flare(node(0, -100, 0), 41, 62, CORONA);
        flare(node(0, 60, 0), 30, 54, CORONA);
        for (int i = 0; i < 3; i++) flare(node(167, -20, i * PI * 2 / 3 + .3), 18, 33, BEACON);
        seal(FIXED, 2, true);
        int segments = quality == 0 ? 48 : 96;
        torus(93, 0, 8, 10, segments, TITAN);
        torus(96, 0, 3, 4, segments, BLUE);
        torus(77, 1, 3, 3, segments, GOLD);
        torus(129, 1, 3, 4, segments, GOLD);
        torus(137, 1, 1.8, 2, segments, BLUE);
        for (int i = 0; i < 48; i++) {
            double a = i * PI / 24, b = (i + 1) * PI / 24;
            int mod = i % 8;
            if (mod == 7) continue;
            sector(108, 2, 15, 10, a + .002, b - .002, mod == 2 || mod == 5 ? GOLD : IVORY);
            sector(111, -5, 15, 5, a + .001, b - .001, DARK);
            sector(118, -4, 2, 2, a + .002, b - .002, mod == 4 ? AMBER : GLASS);
            if (quality != 0) {
                // Recess the viewing gallery in the underside of the rotating pressure hull.
                // A projecting frame and illuminated reveals read at orbital scale.
                sector(110, -8, 13, 2.6, a + .006, b - .006, mod == 3 ? IVORY : TITAN);
                sector(112, -9.5, 5, 1.4, a + .015, b - .015, mod == 1 || mod == 6 ? GOLD : GLASS);
                sector(105, -9, 1.52, 2.4, a + .008, b - .008, mod == 3 ? GLASS : IVORY);
                if (mod == 3 || mod == 4) {
                    pod(a + .034, 119, -6.5, 10, 9, 4, IVORY);
                    pod(a + .034, 122, -9.5, 5, 1.5, 4.6, TITAN);
                    pod(a + .034, 123, -10.5, 4, .92, 2.1, AMBER);
                }
                sector(106, 9, 11, 5, a + .012, b - .012, mod % 3 == 0 ? TITAN : IVORY);
                sector(102, 11, 3, 2, a + .015, b - .015, GOLD);
                pod(a + .03, 115, 3, 9, 14, 3, TITAN);
                beam(node(115, -4, a), node(129, 1, b), .82, IVORY);
            }
            if (mod == 0) {
                pod(a, 86, 0, 116, 7, 7, TITAN);
                pod(a, 58, 3, 49, 3, 5, IVORY);
                pod(a, 136, 1, 21, 13, 16, IVORY);
                pod(a, 141, 0, 13, 14, 8, GOLD);
                pod(a, 147, 1, 4, 5, 12, BLUE);
                beam(node(40, 0, a), node(89, 1, a - .32), 1.1, IVORY);
                beam(node(40, 0, a), node(89, 1, a + .32), 1.1, IVORY);
            }
        }
        seal(WHEEL, 2, false);
        for (int i = 0; i < 6; i++) flare(node(147, 0, i * PI / 3), 15, 32, CORONA);
        seal(WHEEL, 2, true);
        torus(65, 48, 5, 5, segments, IVORY);
        torus(67, 45, 3, 2, segments, AMBER);
        torus(45, -70, 4, 5, segments, TITAN);
        torus(43, -72, 3, 2, segments, BLUE);
        for (int i = 0; i < 12; i++) {
            double t = i * PI / 6;
            pod(t, 44, 48, 49, 4, 3, GOLD);
            pod(t, 30, -70, 33, 3, 3, IVORY);
            if (i % 3 == 0) {
                pod(t, 76, 47, 34, 11, 12, TITAN);
                pod(t, 92, 47, 14, 13, 14, IVORY);
                pod(t, 94, 47, 14, 5, 15, GLASS);
                for (int d = -1; d <= 1; d += 2) {
                    double a = t + d * .119;
                    pod(a, 124, 48, 63, 2.5, 15, SAIL);
                    pod(a, 124, 48, 65, 3, 1.3, GOLD);
                }
                beam(node(92, 45, t), node(92, 88, t), .88, GOLD);
            }
        }
        // Amber collector arcs on opposing arms, with an open gap at each yacht berth.
        for (int j = 0; j < 2; j++) {
            for (int i = 0; i < 33; i++) {
                double t = j * PI + .17 + i * .082;
                sector(173, 10, 1.85, 2.3, t, t + .082, GOLD);
                sector(174, 9, 1.1, 1.6, t, t + .082, i % 6 == 0 ? TITAN : AMBER);
                if (i % 6 == 0) {
                    sector(179, 9, 4.1, 6, t, t + .144, IVORY);
                    beam(node(174, 10, t), node(179, 9, t), 1.4, TITAN);
                }
            }
            double a = j * PI + PI * .5;
            beam(node(140, 47, a - .119), node(173, 10, a), 1.34, GOLD);
            beam(node(140, 47, a + .119), node(173, 10, a), 1.34, GOLD);
        }
        seal(COUNTER, 3, false);
        for (int i = 0; i < 4; i++) flare(node(92, 88, i * PI / 2), 14, 31, BEACON);
        seal(COUNTER, 3, true);
    }
    // Two travelling slipways close off the incomplete tracks. The collar spans all three rails.
    private void gantries() {
        for (int d = -1; d <= 1; d += 2) {
            ID = d;
            for (int k = -1; k <= 1; k += 2) {
                box(v(0, 28 * k, 0), mul(X, 14), mul(Y, 5), mul(Z, 101), TITAN);
                box(v(1, 34 * k, 0), mul(X, 11), mul(Y, 1.6), mul(Z, 89), GLASS);
                box(v(11 * d, 27 * k, 0), mul(X, 4), mul(Y, 5.5), mul(Z, 99), GOLD);
                box(v(16 * d, 27 * k, 0), mul(X, 1.4), mul(Y, 3), mul(Z, 94), AMBER);
                box(v(-2, 0, 96 * k), mul(X, 14), mul(Y, 32), mul(Z, 6), IVORY);
                box(v(2, 0, 102 * k), mul(X, 11), mul(Y, 28), mul(Z, 1.6), BLUE);
                beam(v(-35 * d, 9 * k, k * 55), v(6 * d, 29 * k, k * 90), 3.8, GOLD);
                for (int z = -1; z <= 1; z++) {
                    box(v(-3 * d, k * 34, z * 75), mul(X, 18), mul(Y, 7), mul(Z, 11), IVORY);
                    box(v(-7 * d, k * 42, z * 75), mul(X, 12), mul(Y, 2), mul(Z, 8), BLUE);
                }
            }
        }
        seal(GANTRY, 4, false);
        for (int d = -1; d <= 1; d += 2) {
            ID = d;
            for (int k = -1; k <= 1; k += 2) {
                flare(v(15 * d, 33 * k, 94 * k), 22, 48, BEACON);
                flare(v(15 * d, -33 * k, 94 * k), 17, 41, CORONA);
                for (int i = 0; i < 5; i++) flare(v(16 * d, 4 * k, 36 * (i - 2)), 13, 33, GLINT);
            }
        }
        seal(GANTRY, 4, true);
    }


    // Event ships share the station's indexed mesh and shadow map. The render thread
    // skips every inactive batch. Mark.z identifies articulated pieces within one draw.
    private void activities() {
        for (boolean light : new boolean[] {false, true}) {
            freighter(light);
            sealFeature(SkyCalendar.Kind.FREIGHT, light);
            crane(light);
            sealFeature(SkyCalendar.Kind.ASSEMBLY, light);
            express(light);
            sealFeature(SkyCalendar.Kind.TRAIN, light);
            service(light);
            sealFeature(SkyCalendar.Kind.SERVICE, light);
            squadron(light);
            sealFeature(SkyCalendar.Kind.EXPEDITION, light);
            visitor(light);
            sealFeature(SkyCalendar.Kind.VISITOR, light);
        }
    }

    private void sealFeature(SkyCalendar.Kind kind, boolean light) {
        seal(ACTIVITY + kind.ordinal(), kind.stage, light);
    }

    void plate(double x, double y, double z, double length, double height, double width, int m) {
        box(v(x, y, z), mul(X, length * .5), mul(Y, height * .5), mul(Z, width * .5), m);
    }

    // Octagonal pressure vessels with continuous tapered shoulders and rolled rims.
    private void keel(double x, double end, double r, double tip, double flat, int m) {
        for (int i = 0; i < 8; i++) {
            double a = (i + .5) * PI / 4, b = a + PI / 4;
            Vector3f lo = v(0, flat * sin(a), cos(a)), hi = v(0, flat * sin(b), cos(b));
            face(off(mul(X, x), lo, r), off(mul(X, end), lo, tip),
                    off(mul(X, end), hi, tip), off(mul(X, x), hi, r), m);
        }
    }

    private void tug(boolean light) {
        if (light) {
            flare(v(-9, 0, 0), 4, 32, EXHAUST);
            flare(v(-8, 0, 0), 11, 21, CORONA);
            return;
        }
        plate(0, 0, 0, 18, 5, 6, IVORY);
        plate(5, 1, 0, 6, 3, 6.6, GLASS);
        for (int d = -1; d <= 1; d += 2) {
            beam(v(1, 0, 0), v(-6, 0, d * 6), 1.1, GOLD);
            plate(-5, 0, d * 6, 9, 3, 3, TITAN);
            plate(-9, 0, d * 6, 2, 2, 2, BLUE);
        }
    }

    private void freighter(boolean light) {
        ID = 0;
        if (light) {
            flare(v(67, 0, 0), 19, 32, BEACON);
            flare(v(-56, 23, 0), 12, 27, BEACON);
        } else {
            keel(-69, -38, 13, 19, .92, TITAN);
            keel(-38, 36, 12, 11, .89, DARK);
            keel(36, 54, 16, 15, .91, IVORY);
            keel(54, 64, 15, 8, .91, TITAN);
            keel(64, 69, 8, 7, .91, GOLD);
            plate(0, 9, 0, 119, 6, 12, IVORY);
            plate(-46, 16, 0, 19, 9, 19, IVORY);
            plate(-43, 18, 0, 16, 3, 20, GLASS);
            plate(-56, 20, 0, 2, 7, 2, GOLD);
            plate(49, -11, 0, 8, 3, 13, GLASS);
        }
        for (int d = -1; d <= 1; d += 2) {
            if (light) {
                flare(v(-76, 0, d * 16), 10, 71, EXHAUST);
                flare(v(-76, 0, d * 16), 21, 41, CORONA);
            } else {
                plate(-55, 0, d * 16, 35, 14, 12, IVORY);
                plate(-69, 0, d * 16, 12, 11, 14, TITAN);
                plate(-75, 0, d * 16, 2, 8, 10, BLUE);
                plate(47, 3, d * 14, 13, 3, 2, GLASS);
                plate(1, -12, d * 8, 99, 2, 3, GOLD);
                for (int j = 0; j < 5; j++) {
                    double x = j * 14 - 30;
                    plate(x, -1, d * 14, 13, 17, 11, j % 3 == 0 ? GOLD : TITAN);
                    plate(x, -1, d * 19, 10, 12, 2, j % 3 == 0 ? IVORY : DARK);
                    plate(x, 3, d * 20, 7, 1.7, 1, AMBER);
                    plate(x, -10, d * 14, 9, 1.3, 7, SAIL);
                }
            }
        }
        ID = 1; // telescoping capture collar
        if (light) flare(v(75, 0, 0), 23, 48, CORONA);
        else {
            keel(60, 76, 5.7, 5.7, 1, DARK);
            keel(74, 78, 7.5, 7.5, 1, BLUE);
            plate(77, 0, 0, 2, 10, 10, TITAN);
        }
        for (int i = 2; i <= 3; i++) {
            ID = i;
            tug(light);
        }
    }

    private void crane(boolean light) {
        ID = 0;
        if (light) {
            flare(v(-51, 18, -74), 22, 45, BEACON);
            flare(v(53, 18, -74), 22, 45, CORONA);
        } else {
            for (int d = -1; d <= 1; d += 2) {
                plate(d * 49, 0, -62, 9, 16, 74, TITAN);
                plate(d * 49, 11, -71, 13, 13, 29, IVORY);
                plate(d * 49, 13, -77, 15, 4, 22, GLASS);
                beam(v(d * 49, 7, -76), v(d * 29, -28, -106), 2.5, GOLD);
            }
            plate(0, -29, -106, 110, 6, 8, TITAN);
            plate(0, -30, -111, 103, 2, 2, AMBER);
        }
        ID = 1;
        if (!light) {
            plate(0, 0, 0, 76, 19, 21, TITAN);
            plate(0, -6, -11, 73, 5, 2, GLASS);
            plate(0, -10, 0, 66, 2, 9, BLUE);
            for (int i = -2; i <= 2; i++) plate(i * 16, 3, -9, 12, 8, 7, IVORY);
        }
        for (int d = -1; d <= 1; d += 2) {
            if (light) {
                ID = 1;
                flare(v(d * 36, 1, -15), 23, 71, GLINT);
            } else {
                ID = 2;
                plate(d * 29, 0, .5, 4, 4, 1, GOLD);
            }
        }
    }

    private void express(boolean light) {
        for (int i = 0; i < 8; i++) {
            ID = i;
            if (light) {
                if (i == 0) flare(v(21, 0, 0), 33, 79, CORONA);
                if (i == 7) flare(v(-20, 0, 0), 26, 64, BEACON);
                continue;
            }
            plate(0, 2, 0, 42, 5, 8, DARK);
            plate(0, 0, 0, 37, 12, 14, IVORY);
            plate(0, 0, 0, 35, 6, 14.6, i % 3 == 0 ? AMBER : GLASS);
            plate(0, -6, 0, 36, 2, 10, BLUE);
            if (i == 0) {
                keel(14, 23, 8, 3, .81, TITAN);
                plate(21, 0, 0, 4, 3, 6, WHITE);
            }
        }
    }

    private void service(boolean light) {
        ID = 0;
        tug(light);
        ID = 1;
        if (light) {
            flare(v(1, 0, 0), 21, 57, CORONA);
            flare(v(1, 0, 0), 16, 32, GLINT);
        } else {
            plate(.5, 0, 0, 1, .85, .85, WHITE);
        }
    }

    private void squadron(boolean light) {
        ID = 0;
        if (light) {
            flare(v(-58, 0, 0), 14, 153, EXHAUST);
            flare(v(-58, 0, 0), 39, 54, CORONA);
            flare(v(73, 0, 0), 11, 31, BEACON);
        } else {
            keel(-56, -29, 13, 17, .78, DARK);
            keel(-29, 33, 17, 11, .78, TITAN);
            keel(33, 72, 11, .64, .78, IVORY);
            plate(-11, 12, 0, 29, 7, 11, IVORY);
            plate(-7, 13, 0, 19, 3, 12, GLASS);
            plate(-56, 0, 0, 3, 13, 15, BLUE);
            plate(8, -10, 0, 56, 3, 5, GOLD);
        }
        for (int d = -1; d <= 1; d += 2) {
            if (light) {
                flare(v(-61, 0, d * 28), 8, 122, EXHAUST);
                flare(v(-60, 0, d * 28), 19, 38, CORONA);
            } else {
                beam(v(-41, 2, d * 27), v(43, 0, d * 6), 3.4, IVORY);
                beam(v(-35, -3, d * 13), v(-32, 1, d * 28), 2, GOLD);
                plate(-36, 0, d * 28, 44, 8, 9, TITAN);
                plate(-41, 0, d * 28, 17, 10, 11, IVORY);
                plate(-58, 0, d * 28, 5, 7, 7, BLUE);
                plate(-24, 0, d * 33, 19, 2, 1, BLUE);
                for (int j = 0; j < 5; j++) {
                    plate(-19 + 8 * j, -3, d * (14 - j * .67), 5, 2, 2, AMBER);
                }
            }
        }
        for (int i = 1; i <= 4; i++) {
            ID = i;
            tug(light);
        }
    }

    private void visitor(boolean light) {
        // A recessed luminous core and three independent, hinged nacre vanes. The
        // asymmetrical fins look nothing like the box-section home fleet at a distance.
        ID = 0;
        if (light) {
            flare(O, 44, 103, BEACON);
        } else {
            keel(-23, 0, 1, 17, 1, SAIL);
            keel(0, 6, 17, 16, 1, GOLD);
            keel(6, 19, 16, 6, 1, IVORY);
            keel(19, 24, 6, .2, 1, WHITE);
            for (int i = 0; i < 36; i++) {
                double a = PI * i / 18;
                Vector3f p = v(0, cos(a), sin(a));
                Vector3f q = v(0, -sin(a), cos(a));
                box(mul(p, 31), mul(X, 3), mul(q, 2.8), mul(p, 1.8), i % 6 == 0 ? BLUE : GOLD);
            }
        }
        for (int i = 1; i <= 3; i++) {
            ID = i;
            if (light) {
                flare(v(-24, 76, 22), 23, 37, CORONA);
                continue;
            }
            beam(O, v(-15, 62, 14), 1.85, GOLD);
            for (int j = 0; j < 12; j++) {
                double t = (j + .5) / 12;
                double z = 22 * t * t;
                double wide = 2 + sin(t * PI) * 12;
                Vector3f pos = v(-24 * t * t, 76 * t, z);
                Vector3f arm = v(-48 * t, 76, 44 * t).normalize(3.1f);
                box(pos, arm, mul(X, 2.4), mul(Z, wide), j % 4 == 1 ? SAIL : IVORY);
                box(off(pos, Z, wide), arm, mul(X, 2.6), mul(Z, .84), j % 3 == 1 ? BLUE : GOLD);
            }
            beam(v(3, 16, -8), v(18, 47, -17), 1.4, BLUE);
        }
    }

    private void satellites() {
        int n = quality == 0 ? 3 : quality == 1 ? 7 : 12;
        for (int i = 0; i < n; i++) {
            ID = i;
            box(O, mul(X, 3), mul(Y, 3), mul(Z, 4), GOLD);
            box(O, mul(X, 22), mul(Y, .6), mul(Z, .8), IVORY);
            for (int d = -1; d <= 1; d += 2) box(mul(X, d * 14), mul(X, 8), mul(Y, 4.8), mul(Z, .35), SAIL);
        }
        seal(SATELLITE, 1, false);
        for (int i = 0; i < n; i++) {
            ID = i;
            flare(O, 12, 31, GLINT);
        }
        seal(SATELLITE, 1, true);
    }

    private void traffic() {
        for (int m = TRANSIT; m <= TENDER; m++) {
            if (m == SATELLITE) continue;
            int n = m == TRANSIT ? 10 : m == CONVOY ? 7 : m == SCOUT ? 6 : 4;
            if (quality == 0) n = (n + 1) / 2;
            for (int i = 0; i < n; i++) {
                ID = i;
                box(O, mul(X, 8.5), mul(Y, 1.66), mul(Z, 2.5), TITAN);
                box(v(4, 1.2, 0), mul(X, 5.3), mul(Y, 1), mul(Z, 1.8), IVORY);
                box(v(6, .31, 0), mul(X, 4), mul(Y, .43), mul(Z, 2.65), GLASS);
                for (int d = -1; d <= 1; d += 2) {
                    beam(v(-5, 0, d * 6.2), v(2, 0, d * 1.9), .74, GOLD);
                    box(v(-5, 0, d * 5), mul(X, 3.8), mul(Y, 1.31), mul(Z, 1.11), IVORY);
                    box(v(-9, 0, d * 5), mul(X, .67), mul(Y, .85), mul(Z, .82), BLUE);
                }
                if (m == CONVOY || m == TENDER) {
                    box(v(-1, 1, 0), mul(X, 6), mul(Y, 1), mul(Z, 3.5), IVORY);
                    box(v(-4, 3, 0), mul(X, 1.3), mul(Y, 1.6), mul(Z, 1.4), GOLD);
                }
            }
            int stage = m == TRANSIT ? 4 : m == CONVOY ? 8 : m == SCOUT ? 2 : 3;
            seal(m, stage, false);
            for (int i = 0; i < n; i++) {
                ID = i;
                for (int d = -1; d <= 1; d += 2) flare(v(-9.51, 0, d * 5), 3.7, 23, EXHAUST);
                flare(v(-10, 0, 0), 8, 11, CORONA);
            }
            seal(m, stage, true);
        }
    }
}
