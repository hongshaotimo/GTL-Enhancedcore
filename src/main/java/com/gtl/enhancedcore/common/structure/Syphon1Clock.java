// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.structure.ShellImage.Motion;

public final class Syphon1Clock {
    public static final long QS1 = 725L;
    public static final int CYCLE_TICKS = 180;
    public static final int RAMP_TICKS = 20;
    private static final int PHASE_Q = 1024;
    private static final int RATE_Q = 1024;
    private static final int RATE_BITS = 11;
    private static final int CYCLE_Q = 184320;
    public static final Syphon1Clock.Frame STILL = new Syphon1Clock.Frame(0.0, 0.0F);
    private boolean work;
    private boolean pending;
    private long edge;
    private long pendingSince;
    private int code;

    private static int pack(Syphon1Clock.Frame f) {
        return (int)Math.round(f.phase() * 1024.0) % 184320 << 11 | Math.round(f.speed() * 1024.0F);
    }

    public static boolean valid(int code) {
        return code >= 0 && code >>> 11 < 184320 && (code & 2047) <= 1024;
    }

    public static Syphon1Clock.Frame at(Motion m, long now, float part) {
        return frame(m.has(1), m.event(), m.count(), now, part);
    }

    private static Syphon1Clock.Frame frame(boolean run, long edge, int code, long now, float part) {
        double age = Math.max(0.0, (double)(now - edge) + part);
        double start = (code & 2047) / 1024.0;
        double sign = run ? 1.0 : -1.0;
        double ramp = Math.min(age, 20.0 * (run ? 1.0 - start : start));
        double speed = Math.clamp(start + sign * ramp / 20.0, 0.0, 1.0);
        double drift = (start + speed) * 0.5 * ramp + (run ? age - ramp : 0.0);
        double phase = (code >>> 11) / 1024.0 + drift;
        return new Syphon1Clock.Frame(phase - Math.floor(phase / 180.0) * 180.0, (float)speed);
    }

    void reset(long now) {
        this.work = false;
        this.pending = false;
        this.edge = now;
        this.code = 0;
    }

    void tick(boolean driving, boolean enabled, long now) {
        if (!driving && this.work && enabled) {
            if (!this.pending) {
                this.pending = true;
                this.pendingSince = now;
            }

            driving = now - this.pendingSince < 2L;
        } else {
            this.pending = false;
        }

        if (driving != this.work) {
            this.code = pack(frame(this.work, this.edge, this.code, now, 0.0F));
            this.edge = now;
            this.work = driving;
            this.pending = false;
        }
    }

    Motion motion(boolean fxOff, int palette) {
        return Motion.simple((this.work ? 1 : 0) | (fxOff ? 2 : 0) | (palette & 7) << 3, 725L, this.edge, this.code);
    }

    public record Frame(double phase, float speed) {
        public float amount() {
            return this.speed * this.speed * (3.0F - 2.0F * this.speed);
        }

        public float fieldFrame() {
            double t = this.phase - 10.0;
            return (float)Math.min(287.99997, 72.0 + (t - Math.floor(t / 180.0) * 180.0) * 1.2);
        }
    }
}
