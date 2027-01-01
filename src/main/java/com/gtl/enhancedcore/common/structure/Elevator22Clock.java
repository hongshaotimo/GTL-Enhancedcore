// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.ShellImage.Motion;
import java.io.DataInputStream;
import java.io.IOException;

public final class Elevator22Clock {
    public static final long SE22 = 727L;
    static final int START = 48;
    static final int RUN = 120;
    static final int END = 5880;
    static final int N = 6001;
    static final int Q = 64;
    private static final double FPS = 1.2;
    private static final int RECOVER = 8;
    public static final Elevator22Clock.Frame STILL = new Elevator22Clock.Frame(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, false, true);
    private int mode;
    private int code;
    private long edge;
    private long pending = Long.MIN_VALUE;

    private static Elevator22Clock.Keys load() {
        try {
            Elevator22Clock.Keys var7;
            try (DataInputStream in = new DataInputStream(
                    Elevator22Clock.class.getResourceAsStream("/data/gtl_enhancedcore/structures/motion/space_elevator_mkii.sea2")
                )) {
                if (in.readInt() != 1397052466 || in.readUnsignedShort() != 6001) {
                    throw new IOException("Wrong SE2-2 timing resource");
                }

                float[] e = new float[6001];
                float[] s = new float[6001];

                for (int j = 0; j < 6001; j++) {
                    e[j] = in.readFloat();
                    s[j] = in.readFloat();
                    if (!Float.isFinite(e[j]) || e[j] < 0.0F || e[j] > 20000.0F || !Float.isFinite(s[j]) || s[j] < 0.0F || s[j] > 320.0F) {
                        throw new IOException("Malformed SE2-2 timing");
                    }
                }

                if (in.read() != -1 || e[120] != 0.0F || s[120] != 0.0F || e[5880] != 0.0F || s[5880] != 0.0F) {
                    throw new IOException("Truncated/mismatched SE2-2 timing");
                }

                var7 = new Elevator22Clock.Keys(e, s);
            }

            return var7;
        } catch (RuntimeException | IOException var6) {
            GTLEnhancedcore.LOGGER.warn("SE2-2 timing unavailable; preserving native visuals", var6);
            return null;
        }
    }

    public static boolean ready() {
        return Elevator22Clock.KeyData.DATA != null;
    }

    public static float lift(int car, float sample) {
        Elevator22Clock.Keys keys = Elevator22Clock.KeyData.DATA;
        if (keys == null) {
            return 0.0F;
        } else {
            float[] a = car == 1 ? keys.express : keys.shuttle;
            int f = Math.clamp((long)((int)sample), 0, 5999);
            return a[f] + (a[f + 1] - a[f]) * (Math.clamp(sample, 0.0F, 6000.0F) - f);
        }
    }

    public static boolean valid(int flags, int c) {
        return (flags & -12) == 0 && (0 == (flags & 1) || 0 == (flags & 8)) && c >= 0 && c <= 376320 && (0 != (flags & 8) ? c >= 3072 : c == 0);
    }

    private static float wrap(double f) {
        double end = f < 120.0 ? f : 120.0 + (f - 120.0 - Math.floor((f - 120.0) / 5760.0) * 5760.0);
        return Math.min(Math.nextDown(5880.0F), (float)end);
    }

    private static float velocity(int car, float v) {
        return lift(car, wrap(v + 0.6)) - lift(car, wrap(v - 0.6));
    }

    private static Elevator22Clock.Car recover(int i, float f, double t) {
        double y = lift(i, f);
        double v = velocity(i, f);
        double upper = i == 1 ? 20000.0 : 320.0;
        double acceleration = i == 1 ? 0.023148145833333335 : 0.02857142875;
        double want = Math.abs(v) / acceleration;
        double brake = v == 0.0 ? 0.0 : Math.min(want, 2.0 * (v > 0.0 ? upper - y : y) / Math.abs(v));
        double rest = Math.clamp(y + v * brake * 0.5, 0.0, upper);
        double top = (i == 1 ? 222.2222 : 45.714286) / 20.0;
        double peak = Math.min(top, Math.sqrt(rest * acceleration));
        double ramp = peak / acceleration;
        double cruise = peak == 0.0 ? 0.0 : Math.max(0.0, (rest - peak * ramp) / peak);
        double duration = brake + 2.0 * ramp + cruise;
        if (t < brake) {
            double restored = y + v * t * (1.0 - 0.5 * t / brake);
            return new Elevator22Clock.Car((float)Math.clamp(restored, 0.0, upper), (float)(v * (1.0 - t / brake)), duration);
        } else {
            double age = t - brake;
            if (age >= 2.0 * ramp + cruise) {
                return new Elevator22Clock.Car(0.0F, 0.0F, duration);
            } else if (age < ramp) {
                return new Elevator22Clock.Car((float)Math.clamp(rest - 0.5 * acceleration * age * age, 0.0, upper), (float)(-acceleration * age), duration);
            } else if (age < ramp + cruise) {
                return new Elevator22Clock.Car((float)Math.clamp(rest - 0.5 * peak * ramp - peak * (age - ramp), 0.0, upper), (float)(-peak), duration);
            } else {
                double left = 2.0 * ramp + cruise - age;
                return new Elevator22Clock.Car((float)(0.5 * acceleration * left * left), (float)(-acceleration * left), duration);
            }
        }
    }

    private static float smooth(double f) {
        float a = (float)Math.clamp(f, 0.0, 1.0);
        return a * a * (3.0F - 2.0F * a);
    }

    public static Elevator22Clock.Frame at(Motion m, long now, float part) {
        if (!ready()) {
            return STILL;
        } else {
            double age = Math.max(0.0, (double)(now - m.event()) + part);
            if (m.has(1)) {
                float f = wrap(48.0 + age * 1.2);
                return new Elevator22Clock.Frame(lift(1, f), lift(2, f), velocity(1, f), velocity(2, f), f, smooth((f - 48.0F) / 72.0F), false, false);
            } else if (!m.has(8)) {
                return STILL;
            } else {
                float seed = m.count() / 64.0F;
                Elevator22Clock.Car e = recover(1, seed, age);
                Elevator22Clock.Car s = recover(2, seed, age);
                double length = Math.max(e.duration, s.duration);
                float first = smooth((seed - 48.0F) / 72.0F);
                float amount = first * (1.0F - smooth((age - length) / 60.0));
                return new Elevator22Clock.Frame(e.y, s.y, e.v, s.v, wrap(seed + age * 1.2), amount, true, age >= length);
            }
        }
    }

    void reset(long now) {
        this.mode = this.code = 0;
        this.edge = now;
        this.pending = Long.MIN_VALUE;
    }

    void tick(boolean drive, boolean enabled, long now) {
        if (this.mode == 1 && !drive && enabled) {
            if (this.pending == Long.MIN_VALUE) {
                this.pending = now;
            }

            drive = now - this.pending < 3L;
        } else {
            this.pending = Long.MIN_VALUE;
        }

        if (this.mode == 0 && drive) {
            this.mode = 1;
            this.edge = now;
        } else if (this.mode == 1 && !drive) {
            this.code = Math.round(wrap(48.0 + (now - this.edge) * 1.2) * 64.0F);
            this.edge = now;
            this.mode = 2;
            this.pending = Long.MIN_VALUE;
        } else if (this.mode == 2) {
            Elevator22Clock.Frame frame = at(this.motion(false), now, 0.0F);
            if (frame.grounded && frame.amount <= 1.0E-5F) {
                this.mode = drive ? 1 : 0;
                this.edge = now;
                this.code = 0;
            }
        }
    }

    Motion motion(boolean off) {
        return Motion.simple((this.mode == 1 ? 1 : (this.mode == 2 ? 8 : 0)) | (off ? 2 : 0), 727L, this.edge, this.code);
    }

    private record Car(float y, float v, double duration) {
    }

    public record Frame(float express, float shuttle, float expressV, float shuttleV, float signal, float amount, boolean recovering, boolean grounded) {
        public float p(int car) {
            return car == 1 ? this.express : this.shuttle;
        }

        public float v(int car) {
            return car == 1 ? this.expressV : this.shuttleV;
        }
    }

    private static final class KeyData {
        static final Elevator22Clock.Keys DATA = Elevator22Clock.load();
    }

    private record Keys(float[] express, float[] shuttle) {
    }
}
