package com.gtl.enhancedcore.client.item;

import com.gtl.enhancedcore.common.item.AstralBoostState;
import com.gtl.enhancedcore.common.item.AstralFlightNetwork;
import com.gtl.enhancedcore.common.item.AstralWings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class AstralFlightVisuals {
    private static final Set<AbstractClientPlayer> REMOTE = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<AbstractClientPlayer, FlightPose> POSES = new WeakHashMap<>();
    private static LocalPlayer local;
    private static AstralBoostState motion = new AstralBoostState();
    private static boolean intent;
    private static boolean active;

    private AstralFlightVisuals() {}

    static void tick(Minecraft mc) {
        if (local != mc.player) {
            local = mc.player;
            motion = new AstralBoostState();
            intent = active = false;
            POSES.clear();
            if (local == null) REMOTE.clear();
        }
        if (local == null) return;
        boolean canBoost = AstralBoostState.canBoost(local);
        boolean requested = mc.screen == null && canBoost
                && mc.options.keySprint.isDown() && local.input.forwardImpulse > 0F;
        if (requested != intent) {
            intent = requested;
            AstralFlightNetwork.sendBoostIntent(requested);
        }
        active = motion.update(local.position(), canBoost && AstralBoostState.requestsBoost(local, requested));
        if (mc.level != null) {
            for (AbstractClientPlayer player : mc.level.players()) {
                if (canPose(player)) {
                    POSES.computeIfAbsent(player, ignored -> new FlightPose()).tick(player);
                } else {
                    POSES.remove(player);
                }
            }
        }
    }

    public static void updateRemote(int playerId, boolean boosted) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(playerId) instanceof AbstractClientPlayer player) {
            if (boosted) REMOTE.add(player);
            else REMOTE.remove(player);
        }
    }

    public static boolean isBoosting(Player player) {
        if (player instanceof LocalPlayer) return player == local && active && AstralBoostState.canBoost(player);
        return REMOTE.contains(player) && player.isAlive() && !player.isPassenger()
                && !player.isFallFlying() && AstralWings.isEquipped(player);
    }

    public static AstralFlightRig.Motion sample(AbstractClientPlayer player, float partialTick) {
        FlightPose pose = POSES.get(player);
        return pose == null || !canPose(player) ? AstralFlightRig.Motion.REST : pose.dynamics.sample(partialTick);
    }

    public static float poseProgress(AbstractClientPlayer player, float partialTick) {
        return (float)sample(player, partialTick).boost();
    }

    public static float pitchDegrees(AbstractClientPlayer player, float partialTick) {
        return (float)sample(player, partialTick).pitch();
    }

    public static float rollDegrees(AbstractClientPlayer player, float partialTick) {
        return (float)sample(player, partialTick).roll();
    }

    public static float capeAngle(float degrees, float flightAngle, float progress) {
        return progress >= 0.25F ? flightAngle : Mth.lerp(progress * 4F, degrees, flightAngle);
    }

    private static boolean canPose(AbstractClientPlayer player) {
        return player.isAlive() && !player.isRemoved() && !player.isSpectator() && !player.isPassenger()
                && !player.isInvisible() && !player.isFallFlying() && !player.isAutoSpinAttack()
                && !player.isVisuallySwimming() && !player.isSleeping() && AstralWings.isEquipped(player);
    }

    private static final class FlightPose {
        private AstralFlightRig.Dynamics dynamics = new AstralFlightRig.Dynamics();
        private int lastTick = Integer.MIN_VALUE;
        private float lastYaw;

        void tick(AbstractClientPlayer player) {
            if (player.tickCount == lastTick) return;
            double dx = player.getX()-player.xo, dz = player.getZ()-player.zo, dy = player.getY()-player.yo;
            float turn = Mth.wrapDegrees(player.getYRot()-lastYaw);
            if (lastTick != player.tickCount-1 || dx*dx+dy*dy+dz*dz > AstralBoostState.MAX_STEP*AstralBoostState.MAX_STEP) {
                if (lastTick != Integer.MIN_VALUE) dynamics = new AstralFlightRig.Dynamics();
                turn = 0;
                dx = dy = dz = 0;
            }
            lastTick = player.tickCount;
            lastYaw = player.getYRot();
            double yaw = Math.toRadians(lastYaw);
            double forward = dz*Math.cos(yaw)-dx*Math.sin(yaw);
            double lateral = dx*Math.cos(yaw)+dz*Math.sin(yaw);
            boolean flight = player.getAbilities().flying;
            boolean airborne = flight || !player.onGround();
            double approach = airborne && dy<-.025 ? approach(player, -dy) : 0.;
            dynamics.tick(airborne, flight, isBoosting(player), forward, lateral, dy,
                    turn, Mth.wrapDegrees(lastYaw-player.yBodyRot), approach);
        }

        // One short, vertical collision probe while descending. Only blocks in
        // the player's own column are read. This controls the render pose, not
        // movement, flight permission, or collision handling.
        private static double approach(AbstractClientPlayer player, double descent) {
            var start = player.position().add(0, .0625, 0);
            double reach = Math.min(12., 22.*descent);
            var floor = player.level().clip(new ClipContext(start, start.add(0,-reach-.0625,0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (floor.getType()==HitResult.Type.MISS) return 0.;
            double distance = Math.max(0., player.getY()-floor.getLocation().y);
            double t = Math.clamp((1.-distance/reach)/.71, 0., 1.);
            return t*t*(3.-2.*t);
        }
    }
}
