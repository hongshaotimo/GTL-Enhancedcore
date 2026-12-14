package com.gtl.enhancedcore.client.item;

import com.gtl.enhancedcore.common.item.AstralBoostState;
import com.gtl.enhancedcore.common.item.AstralFlightNetwork;
import com.gtl.enhancedcore.common.item.AstralWings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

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
                boolean boosting = isBoosting(player);
                FlightPose pose = POSES.get(player);
                if (pose == null && boosting) {
                    pose = new FlightPose();
                    POSES.put(player, pose);
                }
                if (pose != null && (!canPose(player) || !pose.tick(boosting))) POSES.remove(player);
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

    public static float poseProgress(AbstractClientPlayer player, float partialTick) {
        FlightPose pose = POSES.get(player);
        return pose == null || !canPose(player) ? 0F : pose.progress(partialTick);
    }

    public static float pitchDegrees(AbstractClientPlayer player, float partialTick) {
        return poseProgress(player, partialTick) * (-90F - Mth.lerp(partialTick, player.xRotO, player.getXRot()));
    }

    public static float capeAngle(float degrees, float flightAngle, float progress) {
        return progress >= 0.25F ? flightAngle : Mth.lerp(progress * 4F, degrees, flightAngle);
    }

    private static boolean canPose(AbstractClientPlayer player) {
        return player.isAlive() && !player.isRemoved() && !player.isSpectator() && !player.isPassenger()
                && !player.isFallFlying() && !player.isAutoSpinAttack() && AstralWings.isEquipped(player);
    }

    private static final class FlightPose {
        private static final int TRANSITION_TICKS = 10;
        private int previous;
        private int current;

        boolean tick(boolean boosting) {
            previous = current;
            current = Mth.clamp(current + (boosting ? 1 : -1), 0, TRANSITION_TICKS);
            return previous != 0 || current != 0;
        }

        float progress(float partialTick) {
            // PlayerRenderer's Elytra ease-in, reversed from the current progress on release.
            float ticks = Mth.lerp(Mth.clamp(partialTick, 0F, 1F), previous, current);
            return ticks * ticks / (TRANSITION_TICKS * TRANSITION_TICKS);
        }
    }
}
