package com.gtl.enhancedcore.common.builder;

import net.minecraft.util.Mth;
import org.joml.Vector4f;

/** The server schedules landings; clients sample this same path without ticking Minecraft entities. */
public final class BuilderMotion {
    public enum Form {
        RUNE(10.0), LATTICE(11.0), TOWER(11.0), CLOUD(11.5), ALTAR(9.5), GATE(11.0),
        HEXAGRAM(10.0), ASTROLABE(11.0), LOTUS(9.5), ECLIPSE(11.0), MANDALA(10.0), KNOT(11.0);

        public final double height;
        Form(double height) { this.height = height; }
    }

    public enum Phase { IDLE, SCAN, SELECT, PLAN, READY, SUMMON, ARRAY, SEND, DONE, CANCEL }

    private static final double TAU = Math.PI * 2;
    public static final int SETTLE_TICKS = 4;

    private BuilderMotion() {}

    // One rail describes HALF a balanced ornament. Its partner is an exact half turn around
    // the roof axis (and, for inclined hoops, a reflection in height). This remains true for
    // incomplete tube sections, odd capacities and independently rotating layers.
    private static final class Rail {
        static final int N = 480;
        final double[] x = new double[N + 1], y = new double[N + 1], z = new double[N + 1], arc = new double[N + 1];
        final boolean invertY;
        double low, high, radius;

        Rail(Form form, int g, int groups) {
            invertY = form == Form.ASTROLABE || form == Form.ECLIPSE || form == Form.HEXAGRAM && g == 0;
            for (int i = 0; i <= N; i++) {
                point(form, g, groups, i, (double) i / N);
                low = Math.min(low, invertY ? -Math.abs(y[i]) : y[i]);
                high = Math.max(high, invertY ? Math.abs(y[i]) : y[i]);
                radius = Math.max(radius, Math.hypot(x[i], z[i]));
                if (i > 0) arc[i] = arc[i - 1] + Math.hypot(Math.hypot(x[i] - x[i-1], z[i] - z[i-1]), y[i] - y[i-1]);
            }
        }

        private void polar(int i, double angle, double r, double h) {
            x[i] = r * Math.cos(angle); z[i] = r * Math.sin(angle); y[i] = h;
        }

        // Straight chords, not a sinusoidal approximation: silhouettes retain their corners.
        private void chord(int i, double segment, double angle, double turn, double r0, double r1, double h) {
            double f = segment - Math.floor(segment);
            x[i] = (1-f)*r0*Math.cos(angle) + f*r1*Math.cos(angle+turn);
            z[i] = (1-f)*r0*Math.sin(angle) + f*r1*Math.sin(angle+turn); y[i] = h;
        }

        private void point(Form form, int g, int groups, int i, double t) {
            double a = Math.PI*t, b = TAU*t;
            switch (form) {
                case RUNE -> { // Eight compass points: longer cardinal blades, recessed dial.
                    if (g == 1) { polar(i, a, .31, .16); break; }
                    double e = 8*t; int k = (int)e;
                    chord(i, e, k*TAU/16, TAU/16, compass(k), compass(k+1), 0);
                }
                case LATTICE -> { // Two open octahedra with staggered equators and polar vertices.
                    if (g == 2) {
                        double e = 2*t; chord(i, e, (int)e*Math.PI/2, Math.PI/2, 1, 1, 0); break;
                    }
                    double e = 4*t; int k = (int)e; double f = e-k;
                    double r = g == 0 ? 1 : .55, h = g == 0 ? 1.13 : .66;
                    double tip = (k%2 == 0 ? f : 1-f);
                    double angle = ((k+1)/2 % 2)*Math.PI/2 + g*Math.PI/4;
                    polar(i, angle, r*(1-tip), (k%4 < 2 ? h : -h)*tip);
                }
                case TOWER -> { // Coiled ascending dragons surrounding a faceted hollow shaft.
                    if (g == 0) {
                        if (t < .8) {
                            double u = t/.8;
                            polar(i, TAU*1.20*u, .50+.12*Math.cos(TAU*u), 1.88*u);
                        } else { // Raised brow and forward-pointing muzzle, distinct from the coils.
                            double u = (t-.8)/.2;
                            polar(i, TAU*(1.20+.10*u), .62+.42*u, 1.88+.30*Math.sin(Math.PI*u)+.10*u);
                        }
                    } else if (g == 1) {
                        polar(i, Math.PI/4, .24+.11*Math.abs(2*t-1), 2.10*t);
                    } else { polar(i, a, .48, 2.14); }
                }
                case CLOUD -> { // Paired tidal arms sweep out of a raised eye into a low galactic disk.
                    if (g == 2) { polar(i, a, .23, .38); z[i] *= .58; break; }
                    // A straight galactic bar feeds two long logarithmic tails. A second,
                    // shorter pair folds below the disk rather than duplicating the first.
                    double u = Math.max(0, (t - .18) / .82);
                    double r = t < .18 ? .10 + .27 * t / .18 : .37 * Math.exp(1.12 * u);
                    polar(i, .78 * TAU * u + g * Math.PI / 2, r * (1 - .17 * g),
                            .24 * (1 - t) + .14 * Math.sin(b) - .19 * g);
                }
                case ALTAR -> { // Twelve trapezoidal gear teeth, octagonal plinth, raised pinion.
                    if (g == 1) {
                        double e = 4*t; chord(i, e, (int)e*TAU/8, TAU/8, .86, .86, -.27); break;
                    }
                    int teeth = g == 0 ? 12 : 8;
                    double e = 2*teeth*t; int k = (int)e;
                    double r = g == 0 ? 1 : .53;
                    chord(i, e, k*TAU/(4*teeth), TAU/(4*teeth), r*tooth(k), r*tooth(k+1), g == 0 ? 0 : .28);
                }
                case GATE -> { // Two upright crescent blades, joined visually by a low threshold.
                    if (g == 1) { polar(i, a, .65, -1.14); z[i] *= .55; break; }
                    double bow = Math.sin(b);
                    x[i] = .30 + Math.abs(bow)*(bow >= 0 ? .80 : .37);
                    y[i] = Math.cos(b); z[i] = .19*y[i]+.10*bow;
                }
                case HEXAGRAM -> { // Mirroring one elevated triangle supplies the other, a tier below.
                    int sides = g == 0 ? 3 : 6;
                    double e = 3*t, turn = TAU/sides, r = g == 0 ? 1 : .39;
                    chord(i, e, Math.PI/2+(int)e*turn, turn, r, r, g == 0 ? .10 : 0);
                }
                case ASTROLABE -> { // Equatorial horizon, steep ecliptic and nearly upright meridian.
                    double tilt = g == 0 ? .98 : g == 1 ? -.27 : 1.44;
                    double r = 1-.19*g, w = g*TAU/6;
                    double u = r*Math.cos(a), v = r*Math.sin(a)*Math.cos(tilt);
                    x[i] = u*Math.cos(w)-v*Math.sin(w); z[i] = u*Math.sin(w)+v*Math.cos(w);
                    y[i] = r*Math.sin(a)*Math.sin(tilt);
                }
                case LOTUS -> { // Each opposite pair has a closed, cupped teardrop outline.
                    double axis = Math.PI*g/groups, tip = (1-Math.cos(b))*.5;
                    double r = .26+(.86-.16*(g%2))*tip;
                    double w = .24*Math.sin(b)*(1-.74*tip);
                    x[i] = r*Math.cos(axis)-w*Math.sin(axis); z[i] = r*Math.sin(axis)+w*Math.cos(axis);
                    y[i] = (.27+.28*(g%2))*tip*tip+.10*(g%2);
                }
                case ECLIPSE -> { // Unfilled occulting disk, pointed corona and a receding limb.
                    double ray = Math.pow(.5+.5*Math.cos(12*a), 4);
                    double r = g == 0 ? .85+.31*ray : g == 1 ? .68 : .57;
                    x[i] = r*Math.cos(a); y[i] = r*Math.sin(a)*.96;
                    z[i] = r*Math.sin(a)*.28 + (g == 2 ? .23 : 0)*Math.cos(a);
                }
                case MANDALA -> { // Two interlaced guilloche ribbons and an inner six-lobed rosette.
                    double lobe = Math.cos((g == 2 ? 6 : 8)*a + g*Math.PI);
                    polar(i, a, g == 2 ? .35+.11*lobe : .77+.20*lobe,
                            g == 2 ? -.19 : (g == 0 ? .085 : -.085)+.045*lobe);
                }
                case KNOT -> { // Vertical (2,3) torus knot: depth separates the three over/under passes.
                    double r = .66+.29*Math.cos(3*a);
                    x[i] = r*Math.sin(2*a); y[i] = r*Math.cos(2*a); z[i] = .36*Math.sin(3*a);
                }
            }
        }

        private static double compass(int k) { return (k&1) != 0 ? .44 : (k&3) == 0 ? 1.10 : .82; }
        private static double tooth(int k) { return (k&3) == 1 || (k&3) == 2 ? 1 : .82; }
    }

    public static final class Field {
        private static final double PITCH = 1.42, SIZE = .82, DOCK_SIZE = .992;
        private static final int LUT = 4096;
        private static final float[] SINE = new float[LUT + 1];
        static {
            for (int i = 0; i < LUT; i++) SINE[i] = (float) Math.sin(TAU * i / LUT);
            SINE[LUT] = SINE[0];
        }
        private final Form form;
        private final int groups, pairs, width, squad, squads, stride;
        private final Rail[] rails;
        private final int[] ends;
        private final double base, thick, path, span, centerY, extent;
        private final double offsetX, roofY, offsetZ, crest, climbPart;
        private final double[] speed;
        private final Pose[] moving, leaving;

        // Transform slot centers only. Keep baked block axes, UVs and dimensions untouched.
        // Each rail shares one live pose and one cached take-off pose for a dispatch group.
        private static final class Pose {
            double tick = Double.NaN, xx, xz, zx, zz, xy, zy, yy, yz, lift;
        }

        public Field(Form form, int capacity, double offsetX, double roofY, double offsetZ) {
            this.form = form;
            this.offsetX = offsetX; this.roofY = roofY; this.offsetZ = offsetZ;
            int n = Math.max(1, capacity);
            pairs = n / 2;
            // Neighboring targets fly in small squads, successive squads take off from different
            // rails. The coprime stride visits every pair once, never duplicating a material slot.
            squad = pairs < 96 ? 1 : pairs < 384 ? 2 : pairs < 2048 ? 4 : 8;
            squads = pairs / squad;
            int step = Math.max(1, (int)(squads*.382));
            while (gcd(step, squads) > 1) step++;
            stride = step;
            groups = switch (form) {
                case LOTUS -> Math.min(6, Math.max(1, pairs)); // Sparse pairs mark petal tips first.
                case KNOT -> 1;
                case RUNE, HEXAGRAM, GATE -> pairs < 12 ? 1 : 2;
                default -> pairs < 8 ? 1 : pairs < 24 ? 2 : 3;
            };
            rails = new Rail[groups]; ends = new int[groups];
            speed = new double[groups]; moving = new Pose[groups]; leaving = new Pose[groups];
            double length = 0, low = 0, high = 0, radius = 0;
            for (int g = 0; g < groups; g++) {
                moving[g] = new Pose(); leaving[g] = new Pose();
                Rail rail = rails[g] = new Rail(form, g, groups);
                length += rail.arc[Rail.N]; low = Math.min(low, rail.low); high = Math.max(high, rail.high);
                radius = Math.max(radius, rail.radius);
            }
            width = Math.max(1, (int)Math.round(Math.cbrt(pairs/(16*length))));
            thick = (width-1)*PITCH*.5;
            span = Math.max(3.4+8*thick, PITCH*pairs/(width*width*length));
            // Precession rotates the entire astrolabe about its own center; all three hoops
            // lie inside the unit sphere before extrusion. Reserve its sweep, not its rest pose.
            if (form == Form.ASTROLABE) { low = -1; high = 1; }
            path = (high-low)*span;
            base = SIZE*.5 + Mth.clamp(form.height*.72+Math.cbrt(n)*.12, 8, 14);
            double corner = Math.sqrt(2)*thick;
            centerY = base-low*span+corner;
            extent = 1+Math.max(1.30*(radius*span+corner), centerY+high*span+corner+.12*span);
            crest = Math.max(.60, roofY + base);
            climbPart = .20 + .30 * Math.min(1, (crest - .60) / 80);
            double cumulative = 0;
            for (int g = 0; g < groups; g++) {
                cumulative += rails[g].arc[Rail.N];
                ends[g] = (int)Math.round(pairs*cumulative/length);
                double rate = switch (form) {
                    case LOTUS -> (g&1) == 0 ? .048 : -.035;
                    case GATE -> .035;
                    case ECLIPSE -> .045; // Keep the projected occulting disk inside its corona.
                    default -> (g&1) == 0 ? .11 : -.083;
                };
                // A giant array should still turn visibly during its hold, not look like a still image.
                double drift = switch (form) { case GATE, ECLIPSE -> .00022; case LOTUS, TOWER -> .00038; default -> .00062; };
                speed[g] = Math.copySign(drift, rate) + rate/(TAU*(4+span));
            }
            frame(0);
        }

        private static int gcd(int a, int b) {
            while (b != 0) { int t = a % b; a = b; b = t; }
            return a;
        }

        /** Bake one slot, sampling each rail by arc length at constant block pitch.
         * Opposite slots share a rotation group; an odd last block is a stationary axial seal. */
        public void seed(int ordinal, Vector4f out) {
            int pair = ordinal / 2;
            if (pair == pairs) { out.set(0, (float)centerY, 0, 0); return; }
            if (pair < squads*squad) pair = (int)((long)(pair/squad)*stride % squads)*squad + pair%squad;
            int g = 0;
            while (pair >= ends[g]) g++;
            int start = g == 0 ? 0 : ends[g-1], count = ends[g]-start, local = pair-start;
            int tubes = width*width, per = count/tubes, rem = count%tubes, split = rem*(per+1);
            int tube = local < split ? local/(per+1) : rem+(local-split)/per;
            int step = local-tube*per-Math.min(tube,rem), steps = per+(tube < rem ? 1 : 0);
            Rail r = rails[g];
            // On polygons the first sample is a vertex, not the middle of a blade or tooth.
            double phase = switch (form) {
                case RUNE, HEXAGRAM, ALTAR, MANDALA, ECLIPSE -> 0;
                case LATTICE -> .375; // Do not stack two sparse samples on the same pole.
                case LOTUS -> steps == 2 ? 0 : .5;
                default -> .5;
            };
            double distance = (step+phase)*r.arc[Rail.N]/steps;
            int lo = 0, hi = Rail.N;
            while (hi-lo > 1) { int mid = (lo+hi)/2; if (r.arc[mid] <= distance) lo=mid; else hi=mid; }
            double dx = r.x[hi]-r.x[lo], dy = r.y[hi]-r.y[lo], dz = r.z[hi]-r.z[lo];
            double segment = r.arc[hi]-r.arc[lo], f = (distance-r.arc[lo])/segment;
            double x = span*(r.x[lo]+f*dx), y = span*(r.y[lo]+f*dy), z = span*(r.z[lo]+f*dz);
            if (width > 1) {
                // Two unit normals. For steep ornaments use a depth reference; a vertical
                // segment of the tower shaft uses a fixed horizontal normal instead.
                double nx, ny, nz;
                if (form == Form.GATE || form == Form.KNOT || form == Form.ECLIPSE) { nx=-dy; ny=dx; nz=0; }
                else { nx=dz; ny=0; nz=-dx; }
                double norm = Math.sqrt(nx*nx+ny*ny+nz*nz);
                if (norm < 1e-12) { nx=1; ny=0; nz=0; } else { nx/=norm; ny/=norm; nz/=norm; }
                double side = (tube%width)*PITCH-thick, depth = ((tube/width)*PITCH-thick)/segment;
                x += side*nx+depth*(dy*nz-dz*ny); y += side*ny+depth*(dz*nx-dx*nz);
                z += side*nz+depth*(dx*ny-dy*nx);
            }
            boolean other = (ordinal&1) != 0;
            out.set((float)(other ? -x : x), (float)(centerY+(other && r.invertY ? -y : y)), (float)(other ? -z : z), g);
        }

        public double formationExtent() { return extent; }

        /** Call once per frame with relativeNow, before sampling slots. */
        public void frame(double tick) {
            for (int g = 0; g < groups; g++) pose(moving[g], g, tick);
        }

        private void pose(Pose p, int g, double tick) {
            if (p.tick == tick) return;
            p.tick = tick;
            double beat = tick / 144.0, breath = .5 - .5 * wave(beat + .25);
            double yaw = speed[g]*tick, sx = 1, sz = 1, sy = 1, pitch = 0, lift = 0;
            switch (form) {
                case LOTUS -> { // Two whorls open out and lower their petals in counterphase.
                    double open = (g & 1) == 0 ? breath : 1 - breath;
                    sx = sz = .78 + .26 * open; sy = 1 - .48 * open;
                }
                case ASTROLABE -> { // Each orbital plane precesses as it revolves.
                    pitch = .040 * wave(beat + g / 3.0); yaw += g * .014 * wave(beat);
                }
                case GATE -> { if (g == 0) sx = 1 + .28 * breath; }
                case ECLIPSE -> { if (g == 0) { sx = sy = .89 + .11 * breath; } }
                case TOWER -> { if (g == 0) { yaw += .07 * wave(beat); lift = .11 * span * breath; } }
                case RUNE -> { if (g == 1) { sx = sz = .78 + .22 * breath; lift = .09 * span * breath; } }
                case LATTICE -> { if (g == 1) { sx = sz = sy = .74 + .26 * breath; yaw -= .07 * wave(beat); } }
                case CLOUD -> { sx = sz = .92 + .08 * wave(beat + .22 * g); }
                case ALTAR -> { if (g == 2) { yaw += .035 * wave(beat); lift = .10 * span * breath; } }
                case HEXAGRAM -> { if (g == 1) { yaw -= .045 * wave(beat); sx = sz = .84 + .16 * breath; } }
                case MANDALA -> yaw += (g == 0 ? .05 : -.04) * wave(beat);
                case KNOT -> { sz = .87 + .30 * breath; sy = .94 + .06 * breath; yaw += .028 * wave(beat); }
            }
            double c = wave(yaw + .25), s = wave(yaw), cp = pitch == 0 ? 1 : wave(pitch + .25), sp = pitch == 0 ? 0 : wave(pitch);
            p.xx = c*sx; p.xz = -s*sz*cp; p.xy = -s*sy*sp;
            p.zx = s*sx; p.zz = c*sz*cp; p.zy = c*sy*sp;
            p.yy = sy*cp; p.yz = -sz*sp; p.lift = lift;
        }

        private static double wave(double turns) {
            double at = (turns - Math.floor(turns)) * LUT;
            int i = (int) at;
            int cell = i & (LUT - 1);
            return SINE[cell] + (SINE[cell + 1] - SINE[cell]) * (at - i);
        }

        /** xyz = builder-relative center, w = upright uniform side length (zero means hidden).
         * appear/depart/land/relativeNow are all ticks since start; infinity means no dispatch.
         * tx/ty/tz are center-to-center block offsets, with no additional half-block translation. */
        public void sample(int ordinal, Vector4f seed, double appear, double depart, double land,
                           int lift, double relativeNow, float tx, float ty, float tz, Vector4f out) {
            if (relativeNow < appear) { out.set(0, .6f, 0, 0); return; }
            if (relativeNow >= land) { out.set(tx, ty, tz, (float) DOCK_SIZE); return; }
            int g = (int) seed.w;
            boolean sent = relativeNow >= depart;
            // Capture the moving formation at its actual dispatch instant (also on late joins).
            Pose pose = sent ? leaving[g] : moving[g];
            if (sent && pose.tick != depart) pose(pose, g, depart);
            double h0 = seed.y - centerY;
            double x = seed.x*pose.xx + seed.z*pose.xz + h0*pose.xy;
            double z = seed.x*pose.zx + seed.z*pose.zz + h0*pose.zy;
            double y = centerY + h0*pose.yy + seed.z*pose.yz + pose.lift, size = SIZE;
            double age = relativeNow - appear;
            if (!sent && lift > 0 && age < lift) {
                // A narrow column climbs out of the actual emitter. Only after its crest clears the
                // roof does the column cross the footprint and open into full-size orbital rails.
                double delay = .18 * g / Math.max(1, groups - 1) + .22 * Mth.clamp((y - base) / (5 + path), 0, 1);
                double t = (age / lift - delay) / (1 - delay);
                double rise = ease(t / climbPart), spread = ease((t - climbPart) / (1 - climbPart));
                double jet = .06 * rise * (1 - spread), fan = jet + spread;
                double curl = .17 * (1 - spread), cc = wave(curl + .25), ss = wave(curl);
                out.set((float) (offsetX * spread + (x * cc - z * ss) * fan),
                        (float) (.60 + (crest - .60) * rise + (y - base) * jet + (roofY + y - crest) * spread),
                        (float) (offsetZ * spread + (x * ss + z * cc) * fan), (float) (size * fan));
                return;
            }
            if (sent) {
                double p = (relativeNow - depart) / (land - depart);
                // A quartic spine: peel off tangentially, pass through the stream's outlet,
                // then approach from above the target. A finite-width outlet preserves parallel
                // cables/rows rather than collecting every dispatched block at a single point.
                double bend = Math.copySign(.48, speed[g]);
                double outlet = switch (form) {
                    case TOWER, GATE, ASTROLABE -> .24;
                    case CLOUD, MANDALA, LOTUS -> .78;
                    default -> .55;
                };
                double h = switch (form) {
                    case TOWER, GATE -> -.30 * y;
                    default -> 3 + span * .16;
                };
                double q = ease(p / .84), v = 1 - q, v2 = v * v, q2 = q * q;
                double a = v2 * v2, b = 4 * v2 * v * q, mid = 6 * v2 * q2, d = q2 * q * (4 - 3 * q);
                double k = a + b + mid * outlet, turnWeight = (b + mid * outlet) * bend;
                double fromX = x;
                // Bend about the roof axis, not the emitter. Express the true landing in that
                // same local frame before blending; translating the whole curve would move the target.
                x = k * x - turnWeight * z + d * (tx - offsetX);
                z = k * z + turnWeight * fromX + d * (tz - offsetZ);
                double targetY = ty - roofY;
                double u = ease(p), left = 1 - u;
                y = left * left * left * y + 3 * left * left * u * (y + h)
                        + 3 * left * u * u * (targetY + 2 + span * .16) + u * u * u * targetY;
                size += (DOCK_SIZE - size) * ease((p - .65) / .35);
            }
            out.set((float) (offsetX + x), (float) (roofY + y), (float) (offsetZ + z), (float) size);
        }
    }

    public static double ease(double x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }
}
