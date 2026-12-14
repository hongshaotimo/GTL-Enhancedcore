package com.gtl.enhancedcore.common.structure;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** The server owns the path; the client uses the same curve between ticks. Coordinates are at eye height. */
public record DraconicCapturePath(Vec3 center, Vec3 entryEye) {
    public static final int PULL_TICKS = 100, END_TICKS = 140;

    public Vec3 eye(double age) {
        double t = Mth.clamp(age / PULL_TICKS, 0, 1);
        double distance = (1 - t) * (1 + t + .26 * t * t);
        double sweep = Math.toRadians(72) * t * t;
        return center.add(entryEye.subtract(center).scale(distance).yRot((float) sweep));
    }

    public Vec3 sight(double age, Vec3 eye) {
        var toward = center.subtract(eye);
        return toward.lengthSqr() > 1.0E-6 ? toward : center.subtract(eye(Math.min(age, PULL_TICKS - 1)));
    }

    public static float yaw(Vec3 direction, float fallback) {
        return Math.hypot(direction.x, direction.z) < 1.0E-4 ? fallback
                : (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
    }

    public static float pitch(Vec3 direction, float fallback) {
        return direction.lengthSqr() < 1.0E-8 ? fallback
                : (float) -Math.toDegrees(Math.atan2(direction.y, Math.hypot(direction.x, direction.z)));
    }
}
