package com.gtl.enhancedcore.common.item;

import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class AstralFlightController {
    private static final String DATA = GTLEnhancedcore.MOD_ID + ":astral_regalia";
    private static final int[] SPEEDS = {1, 2, 4, 8, 12, 16, 20};
    static final float VANILLA_SPEED = 0.05F;
    private static final int SLOWDOWN_TICKS = 16;
    private static final Map<ServerPlayer, Boost> BOOSTS = new WeakHashMap<>();

    private AstralFlightController() {}

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (!canUse(player)) {
            clearBoost(player);
            deactivate(player);
            return;
        }
        CompoundTag state = activate(player);
        CompoundTag preferences = preferences(player);
        applyFlight(player, state, SPEEDS[tier(preferences)]);
        updateBoost(player);
        applyVision(player, state, !preferences.getBoolean("NightVisionOff"));
    }

    static void setBoostIntent(ServerPlayer player, boolean sprintIntent) {
        if (sprintIntent && AstralBoostState.canBoost(player)) {
            BOOSTS.computeIfAbsent(player, ignored -> new Boost()).sprintIntent = true;
        } else {
            Boost boost = BOOSTS.get(player);
            if (boost != null) boost.sprintIntent = false;
        }
    }

    private static void updateBoost(ServerPlayer player) {
        if (!AstralBoostState.canBoost(player)) {
            clearBoost(player);
            return;
        }
        Boost boost = BOOSTS.computeIfAbsent(player, ignored -> new Boost());
        boolean active = boost.motion.update(player.position(), AstralBoostState.requestsBoost(player, boost.sprintIntent));
        if (active != boost.active) {
            boost.active = active;
            AstralFlightNetwork.broadcastBoost(player, active);
        }
    }

    private static void clearBoost(ServerPlayer player) {
        Boost boost = BOOSTS.remove(player);
        if (boost != null && boost.active) AstralFlightNetwork.broadcastBoost(player, false);
    }

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer observer && event.getTarget() instanceof ServerPlayer flyer) {
            Boost boost = BOOSTS.get(flyer);
            if (boost != null && boost.active) AstralFlightNetwork.sendBoost(observer, flyer, true);
        }
    }

    private static final class Boost {
        final AstralBoostState motion = new AstralBoostState();
        boolean sprintIntent;
        boolean active;
    }

    static void cycleSpeed(ServerPlayer player) {
        if (!canUse(player)) return;
        CompoundTag state = activate(player);
        CompoundTag preferences = preferences(player);
        int current = tier(preferences);
        int next = (current + 1) % SPEEDS.length;
        if (next == 0 && player.getAbilities().flying) {
            state.putLong("SlowdownUntil", player.level().getGameTime() + SLOWDOWN_TICKS);
        }
        preferences.putInt("Tier", next);
        applyFlight(player, state, SPEEDS[next]);
        player.displayClientMessage(Component.translatable(
                "message.gtl_enhancedcore.astral_flight_speed", SPEEDS[next]), true);
    }

    static void resetSpeed(ServerPlayer player) {
        if (!canUse(player)) return;
        CompoundTag state = activate(player);
        CompoundTag preferences = preferences(player);
        preferences.putInt("Tier", 0);
        if (player.getAbilities().flying) {
            state.putLong("SlowdownUntil", player.level().getGameTime() + SLOWDOWN_TICKS);
        }
        applyFlight(player, state, SPEEDS[0]);
        player.displayClientMessage(Component.translatable(
                "message.gtl_enhancedcore.astral_flight_speed_reset"), true);
    }

    static void toggleVision(ServerPlayer player) {
        if (!canUse(player)) return;
        CompoundTag preferences = preferences(player);
        boolean enabled = preferences.getBoolean("NightVisionOff");
        preferences.putBoolean("NightVisionOff", !enabled);
        applyVision(player, activate(player), enabled);
        player.displayClientMessage(Component.translatable(enabled
                ? "message.gtl_enhancedcore.astral_night_vision_on"
                : "message.gtl_enhancedcore.astral_night_vision_off"), true);
    }

    public static float movementLimit(ServerPlayer player, float vanillaLimit) {
        if (!player.getAbilities().flying || !canUse(player)
                || !(player.getPersistentData().get(DATA) instanceof CompoundTag state)) return vanillaLimit;

        float speed = VANILLA_SPEED * SPEEDS[tier(preferences(player))];
        long slowdown = state.getLong("SlowdownUntil") - player.level().getGameTime();
        if (slowdown > 0 && slowdown <= SLOWDOWN_TICKS) speed = VANILLA_SPEED * SPEEDS[SPEEDS.length - 1];
        // Air drag is 0.91, sprint doubles horizontal acceleration, and vertical input is damped by 0.6.
        float distance = 24F * speed;
        return Math.max(vanillaLimit, distance * distance);
    }

    private static boolean canUse(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && AstralWings.isEquipped(player);
    }

    private static CompoundTag preferences(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        CompoundTag persistent = data.getCompound(Player.PERSISTED_NBT_TAG);
        if (!data.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) {
            data.put(Player.PERSISTED_NBT_TAG, persistent);
        }
        if (persistent.get(DATA) instanceof CompoundTag preferences) return preferences;
        CompoundTag preferences = new CompoundTag();
        persistent.put(DATA, preferences);
        return preferences;
    }

    private static int tier(CompoundTag preferences) {
        int tier = preferences.getInt("Tier");
        return tier >= 0 && tier < SPEEDS.length ? tier : 0;
    }

    private static CompoundTag activate(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (data.get(DATA) instanceof CompoundTag state) return state;
        CompoundTag state = new CompoundTag();
        state.putBoolean("MayFly", player.getAbilities().mayfly);
        state.putFloat("FlyingSpeed", player.getAbilities().getFlyingSpeed());
        state.putInt("GameMode", player.gameMode.getGameModeForPlayer().getId());
        data.put(DATA, state);
        return state;
    }

    private static void applyFlight(ServerPlayer player, CompoundTag state, int multiplier) {
        Abilities abilities = player.getAbilities();
        int mode = player.gameMode.getGameModeForPlayer().getId();
        if (state.getInt("GameMode") != mode) {
            state.putInt("GameMode", mode);
            state.putBoolean("MayFly", abilities.mayfly);
        }
        float speed = VANILLA_SPEED * multiplier;
        if (abilities.mayfly && abilities.getFlyingSpeed() == speed) return;
        abilities.mayfly = true;
        abilities.setFlyingSpeed(speed);
        state.putFloat("AppliedSpeed", speed);
        player.onUpdateAbilities();
    }

    private static void deactivate(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (!(data.get(DATA) instanceof CompoundTag state)) return;
        applyVision(player, state, false);
        Abilities abilities = player.getAbilities();
        boolean changed = false;
        if (state.getInt("GameMode") == player.gameMode.getGameModeForPlayer().getId()
                && !state.getBoolean("MayFly") && !player.isCreative() && !player.isSpectator()) {
            changed = abilities.mayfly || abilities.flying;
            abilities.mayfly = false;
            abilities.flying = false;
        }
        if (state.contains("AppliedSpeed") && abilities.getFlyingSpeed() == state.getFloat("AppliedSpeed")) {
            float originalSpeed = state.getFloat("FlyingSpeed");
            changed |= abilities.getFlyingSpeed() != originalSpeed;
            abilities.setFlyingSpeed(originalSpeed);
        }
        data.remove(DATA);
        if (changed) player.onUpdateAbilities();
    }

    private static void applyVision(ServerPlayer player, CompoundTag state, boolean enabled) {
        MobEffectInstance current = player.getEffect(MobEffects.NIGHT_VISION);
        boolean owned = state.getBoolean("OwnsVision") && current != null && current.isInfiniteDuration()
                && current.getAmplifier() == 0 && current.isAmbient() && !current.isVisible() && !current.showIcon();
        if (!owned) state.remove("OwnsVision");
        if (enabled && current == null && player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,
                MobEffectInstance.INFINITE_DURATION, 0, true, false, false))) {
            state.putBoolean("OwnsVision", true);
        } else if (!enabled && owned && player.removeEffect(MobEffects.NIGHT_VISION)) {
            state.remove("OwnsVision");
        }
    }
}
