// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

public final class Dt3Frame {
    public final Placement placement;
    public final AABB bounds;
    public final long tick;
    public final int mask;
    public final int heat;
    public final boolean effects;
    private final int clocks;
    private final int ramps;

    public Dt3Frame(Placement p, long t, int mask, int heat, int clocks, int ramps, boolean effects) {
        this.placement = p;
        this.tick = t;
        this.mask = mask;
        this.heat = heat;
        this.clocks = clocks;
        this.ramps = ramps;
        this.effects = effects;
        Vector3f lo = new Vector3f();
        Vector3f hi = new Vector3f();
        p.basis().transformAab(new Vector3f(-94.0F, -1.0F, -54.0F), new Vector3f(94.0F, 132.0F, 50.0F), lo, hi);
        this.bounds = new AABB(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z).move(p.center());
    }

    public int clocks() {
        return this.clocks;
    }

    public int ramps() {
        return this.ramps;
    }

    private int clock(int lane) {
        return this.clocks >>> 8 * lane & 0xFF;
    }

    private int ramp(int lane) {
        return this.ramps >>> 8 * lane & 0xFF;
    }

    public static int advance(int age, long dt) {
        long n = age + Math.max(0L, dt);
        return (int)(n < 20L ? n : 20L + (n - 20L) % 160L);
    }

    public int nextClock(int lane, long t) {
        long dt = Math.clamp(t - this.tick, 0L, 60L);
        boolean work = (this.mask & 1 << lane) != 0;
        return work ? advance(this.clock(lane), dt) : (dt >= this.ramp(lane) ? 0 : this.clock(lane));
    }

    public int nextRamp(int lane, long t) {
        long dt = Math.clamp(t - this.tick, 0L, 60L);
        return (int)Math.clamp(this.ramp(lane) + ((this.mask & 1 << lane) != 0 ? dt : -dt), 0L, 20L);
    }

    public Dt3Frame.Pose pose(int lane, long t, float partial) {
        double dt = Math.clamp((double)(t - this.tick) + partial, 0.0, 60.0);
        boolean work = (this.mask & 1 << lane) != 0;
        double at = this.clock(lane) + (work ? dt : 0.0);
        float f = (float)(at < 20.0 ? 48.0 + 1.2 * at : 72.0 + 1.2 * ((at - 20.0) % 160.0));
        float g = (float)Math.clamp((this.ramp(lane) + (work ? dt : -dt)) / 20.0, 0.0, 1.0);
        return new Dt3Frame.Pose(f, g * g * (3.0F - 2.0F * g));
    }

    public static int bank(int solid) {
        return (solid - 1) / 2;
    }

    public static float travel(int group, int axis, Dt3Frame.Pose p) {
        return group == 0 ? 0.0F : p.interpolate(Dt3Pose.get(group, axis, 16.0F), Dt3Pose.get(group, axis, p.frame()));
    }

    public void travelAt(long t, float partial, float[] offsets) {
        for (int lane = 0; lane < 3; lane++) {
            Dt3Frame.Pose p = this.pose(lane, t, partial);

            for (int g = 1 + 2 * lane; g < Math.min(6, 3 + 2 * lane); g++) {
                offsets[g * 2] = travel(g, 0, p);
                offsets[g * 2 + 1] = travel(g, 1, p);
            }
        }
    }

    public static Dt3Frame idle(Placement p) {
        return new Dt3Frame(p, 0L, 0, 36000, 0, 0, true);
    }

    public record Pose(float frame, float gain) {
        public float interpolate(float a, float b) {
            return a + this.gain * (b - a);
        }
    }
}
