// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.structure.ShellImage.Motion;

public final class Mass1Clock {
    public static final long AM1 = 721L;
    public static final int PLASMA = 16;
    public static final int CYCLE_TICKS = 180;
    public static final int RETURN_TICKS = 20;
    public static final Mass1Clock.Frame STANDBY = new Mass1Clock.Frame(48.0F, 1.0F);
    private boolean work;
    private boolean pending;
    private long pendingSince;
    private long edge;
    private int encode = packed(48.0F, 1.0F);

    private static int packed(float from, float exposure) {
        return Math.round(Math.clamp(exposure, 0.0F, 1.0F) * 4096.0F) * 4096 + Math.min(3455, Math.round(from * 12.0F));
    }

    public static Mass1Clock.Frame frame(boolean running, long edge, int code, long tick, float partial) {
        double age = Math.max(0.0, (double)(tick - edge) + partial);
        float from = (code & 4095) / 12.0F;
        float exposure = (code >>> 12) / 4096.0F;
        if (running) {
            double f = from + age * 1.2;
            if (f >= 288.0) {
                f = 72.0 + (f - 72.0) % 216.0;
            }

            exposure = Math.min(1.0F, exposure + (float)age / 20.0F);
            return new Mass1Clock.Frame((float)f, smooth(exposure));
        } else {
            return new Mass1Clock.Frame(from, smooth(Math.max(0.0F, exposure - (float)age / 20.0F)));
        }
    }

    private static float smooth(float v) {
        return v * v * (3.0F - 2.0F * v);
    }

    public static boolean valid(int code) {
        return code >>> 12 <= 4096 && (code & 4095) >= 576 && (code & 4095) < 3456;
    }

    public Motion motion(boolean invisible, int fluid) {
        return Motion.simple((this.work ? 1 : 0) | (invisible ? 2 : 0) | (fluid == 2 ? 16 : 0), 721L, this.edge, this.encode);
    }

    void reset(long now) {
        this.work = false;
        this.pending = false;
        this.edge = now;
        this.encode = packed(48.0F, 0.0F);
    }

    void tick(boolean next, boolean enabled, long now) {
        if (!next && this.work && enabled) {
            if (!this.pending) {
                this.pending = true;
                this.pendingSince = now;
            }

            next = now - this.pendingSince < 2L;
        } else if (next || !enabled) {
            this.pending = false;
        }

        if (next != this.work) {
            float exposure = Math.clamp((this.encode >>> 12) / 4096.0F + (float)((now - this.edge) * (this.work ? 1 : -1)) / 20.0F, 0.0F, 1.0F);
            float f = frame(this.work, this.edge, this.encode, now, 0.0F).frame();
            if (next && exposure == 0.0F) {
                f = 48.0F;
                exposure = 1.0F;
            }

            this.encode = packed(f, exposure);
            this.edge = now;
            this.work = next;
            this.pending = false;
        }
    }

    public record Frame(float frame, float amount) {
    }
}
