package com.gtl.enhancedcore.common.item;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class AstralBoostState {
    public static final double MAX_STEP = 24.0;
    private static final float AUTO_BOOST_SPEED = AstralFlightController.VANILLA_SPEED * 1.2F;
    private static final double START_SPEED = 0.36;
    private static final double STOP_SPEED = 0.24;

    private Vec3 lastPosition;
    private boolean active;

    public static boolean canBoost(Player player) {
        return player.isAlive() && !player.isSpectator() && !player.isPassenger() && !player.isFallFlying()
                && player.getAbilities().flying && AstralWings.isEquipped(player);
    }

    public static boolean requestsBoost(Player player, boolean sprintIntent) {
        return sprintIntent || player.getAbilities().getFlyingSpeed() >= AUTO_BOOST_SPEED;
    }

    public boolean update(Vec3 position, boolean requested) {
        double step = lastPosition == null ? 0 : position.distanceToSqr(lastPosition);
        lastPosition = position;
        double threshold = active ? STOP_SPEED : START_SPEED;
        active = requested && step >= threshold * threshold && step <= MAX_STEP * MAX_STEP;
        return active;
    }
}
