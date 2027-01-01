// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.structure.ShellImage.Motion;

public final class Bagua2Clock {
    public static final long FX2 = 726L;
    public static final int PREHEAT = 30;
    public static final int RECOVERY = 30;
    public static final int PERIOD = 180;
    private static final int PHASE_Q = 64;
    private static final int AMOUNT_Q = 1024;
    private static final int SHIFT = 11;
    public static final Bagua2Clock.Frame STILL = new Bagua2Clock.Frame(0.0F, 0.0F);
    private boolean running;
    private boolean pending;
    private long edge;
    private long pendingSince;
    private int code;

    private static int pack(Bagua2Clock.Frame p) {
        return Math.round(p.fieldFrame * 64.0F) << 11 | Math.round(p.intensity * 1024.0F);
    }

    public static boolean valid(int c) {
        int p = c >>> 11;
        return c >= 0 && (p == 0 || p >= 3072 && p <= 19200) && (c & 2047) <= 1024 && (p != 0 || c == 0);
    }

    private static float smooth(double x) {
        float k = (float)Math.clamp(x, 0.0, 1.0);
        return k * k * (3.0F - 2.0F * k);
    }

    private static float wrap(double f) {
        return f < 84.0 ? (float)f : Math.min(Math.nextDown(300.0F), (float)(84.0 + (f - 84.0 - Math.floor((f - 84.0) / 216.0) * 216.0)));
    }

    private static Bagua2Clock.Frame frame(boolean working, long edge, int c, long now, float pt) {
        double age = Math.max(0.0, (double)(now - edge) + pt);
        float phase = (c >>> 11) / 64.0F;
        float amplitude = (c & 2047) / 1024.0F;
        if (!working) {
            return amplitude != 0.0F && !(age >= 30.0) ? new Bagua2Clock.Frame(phase, amplitude * (1.0F - smooth(age / 30.0))) : STILL;
        } else {
            return amplitude == 0.0F
                ? new Bagua2Clock.Frame(wrap(48.0 + age * 1.2), 1.0F)
                : new Bagua2Clock.Frame(wrap(phase + age * 1.2), amplitude + (1.0F - amplitude) * smooth(age / 30.0));
        }
    }

    public static Bagua2Clock.Frame at(Motion m, long now, float pt) {
        return frame(m.has(1), m.event(), m.count(), now, pt);
    }

    void reset(long now) {
        this.running = false;
        this.pending = false;
        this.edge = now;
        this.code = 0;
    }

    void tick(boolean work, boolean enabled, long now) {
        if (!work && this.running && enabled) {
            if (!this.pending) {
                this.pending = true;
                this.pendingSince = now;
            }

            work = now - this.pendingSince < 2L;
        } else {
            this.pending = false;
        }

        if (work != this.running) {
            this.code = pack(frame(this.running, this.edge, this.code, now, 0.0F));
            this.edge = now;
            this.running = work;
            this.pending = false;
        }
    }

    Motion motion(boolean fxOff) {
        return Motion.simple((this.running ? 1 : 0) | (fxOff ? 2 : 0), 726L, this.edge, this.code);
    }

    public record Frame(float fieldFrame, float intensity) {
    }
}
