// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.structure.ShellImage.Motion;

public final class NeutronAna2Clock {
    public static final long ANA2 = 728L;
    public static final int CYCLE_TICKS = 240;
    public static final int RAMP_TICKS = 40;
    private static final int Q = 1024;
    private static final int BITS = 11;
    private static final int MASK = 2047;
    private static final int CYCLE_Q = 245760;
    private static final int START_CODE = 419430400;
    public static final NeutronAna2Clock.Frame STILL = new NeutronAna2Clock.Frame(200.0, 0.0F);
    private boolean work;
    private boolean pending;
    private long edge;
    private long pendingSince;
    private int code = 419430400;

    private static float ease(float s) {
        s = Math.clamp(s, 0.0F, 1.0F);
        return s * s * (3.0F - 2.0F * s);
    }

    private static int pack(NeutronAna2Clock.Frame f) {
        int p = (int)Math.round(f.phase() * 1024.0) % 245760;
        return p << 11 | Math.round(f.charge() * 1024.0F);
    }

    public static boolean valid(int code) {
        return code >= 0 && code >>> 11 < 245760 && (code & 2047) <= 1024;
    }

    public static NeutronAna2Clock.Frame at(Motion m, long now, float part) {
        return frame(m.has(1), m.event(), m.count(), now, part);
    }

    private static NeutronAna2Clock.Frame frame(boolean run, long edge, int code, long now, float part) {
        double age = Math.max(0.0, (double)(now - edge) + part);
        double charge = (code & 2047) / 1024.0;
        double dt = run ? age : Math.min(age, charge * 40.0);
        double p = (code >>> 11) / 1024.0 + dt;
        return new NeutronAna2Clock.Frame(p - Math.floor(p / 240.0) * 240.0, (float)Math.clamp(charge + (run ? 1 : -1) * dt / 40.0, 0.0, 1.0));
    }

    void reset(long now) {
        this.work = this.pending = false;
        this.edge = now;
        this.code = 419430400;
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

    Motion motion(boolean fxOff) {
        return Motion.simple((this.work ? 1 : 0) | (fxOff ? 2 : 0), 728L, this.edge, this.code);
    }

    public record Frame(double phase, float charge) {
        public float load() {
            return NeutronAna2Clock.ease(this.charge);
        }

        public float visible() {
            return NeutronAna2Clock.ease((this.charge - 0.3F) / 0.7F);
        }

        public float fieldFrame() {
            return (float)Math.min(359.99997, 72.0 + 1.2 * this.phase);
        }
    }
}
