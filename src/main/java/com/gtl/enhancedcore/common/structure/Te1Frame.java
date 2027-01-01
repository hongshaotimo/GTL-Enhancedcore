// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

public final class Te1Frame {
    public final Placement placement;
    public final AABB bounds;
    public final long tick;
    public final boolean rolling;
    public final boolean effects;
    public final Te1Clock.State clock;

    public Te1Frame(Placement p, long t, boolean run, boolean fx, Te1Clock.State clock) {
        this.placement = p;
        this.tick = t;
        this.rolling = run;
        this.effects = fx;
        this.clock = clock;
        Vector3f a = new Vector3f();
        Vector3f b = new Vector3f();
        p.basis().transformAab(new Vector3f(-63.0F, -1.0F, -48.0F), new Vector3f(63.0F, 131.0F, 53.0F), a, b);
        this.bounds = new AABB(a.x, a.y, a.z, b.x, b.y, b.z).move(p.center());
    }

    public Te1Clock.State pose(long t, float partial) {
        return this.clock.advance(this.rolling, Math.clamp((double)(t - this.tick) + partial, 0.0, 60.0));
    }

    static Te1Frame idle(Placement p) {
        return new Te1Frame(p, 0L, false, true, Te1Clock.State.IDLE);
    }
}
