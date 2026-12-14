package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.network.DraconicCapturePacket;
import com.gtl.enhancedcore.network.GTLEnhancedcoreNetworkHandler;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.Set;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class DraconicCaptureServer {
    private static final String KEY = "GTLDraconicCapture";
    private static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE,
            GTLEnhancedcore.id("draconic_annihilation"));

    private DraconicCaptureServer() {}

    public static boolean controlsMovement(ServerPlayer player) {
        return player.isAlive() && player.getPersistentData().contains(KEY, Tag.TAG_COMPOUND);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!player.isAlive()) continue;
            if (controlsMovement(player)) {
                updateCapture(server, player, now);
            } else {
                tryCapture(player.serverLevel(), player, now);
            }
        }
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && controlsMovement(player)) {
            var data = player.getPersistentData().getCompound(KEY);
            var level = player.serverLevel();
            if (level.dimension().location().toString().equals(data.getString("dimension"))) {
                int age = age(data, level.getServer().overworld().getGameTime());
                send(player, new DraconicCapturePacket(path(data, player), age));
            }
        }
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) {
        event.getOriginal().getPersistentData().remove(KEY);
        event.getEntity().getPersistentData().remove(KEY);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getPersistentData().contains(KEY)) {
            release(player);
            send(player, DraconicCapturePacket.STOP);
        }
    }

    private static void tryCapture(ServerLevel level, ServerPlayer player, long now) {
        var center = DraconicVolumes.of(level).captureCenter(player.blockPosition(), player.position());
        if (center == null) return;
        var path = new DraconicCapturePath(center, player.getEyePosition());
        var data = new CompoundTag();
        data.putLong("start", now);
        data.putString("dimension", level.dimension().location().toString());
        data.putDouble("x", center.x);
        data.putDouble("y", center.y);
        data.putDouble("z", center.z);
        saveEntry(data, path.entryEye());
        player.getPersistentData().put(KEY, data);
        player.stopRiding();
        player.stopFallFlying();
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        send(player, new DraconicCapturePacket(path, 0));
    }

    private static void updateCapture(MinecraftServer server, ServerPlayer player, long now) {
        var data = player.getPersistentData().getCompound(KEY);
        int age = age(data, now);
        var dimension = ResourceLocation.tryParse(data.getString("dimension"));
        var target = dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (target == null) {
            release(player);
            send(player, DraconicCapturePacket.STOP);
            return;
        }
        var path = path(data, player);
        var eye = path.eye(age);
        var toward = path.sight(age, eye);
        float yaw = DraconicCapturePath.yaw(toward, player.getYRot());
        float pitch = DraconicCapturePath.pitch(toward, player.getXRot());
        Vec3 feet = eye.subtract(0, player.getEyeHeight(), 0);
        if (player.level() != target) {
            player.teleportTo(target, feet.x, feet.y, feet.z, Set.of(), yaw, pitch);
            if (age < DraconicCapturePath.END_TICKS) send(player, new DraconicCapturePacket(path, age));
        } else {
            player.setPos(feet.x, feet.y, feet.z);
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.setYHeadRot(yaw);
            target.getChunkSource().move(player);
        }
        player.noPhysics = true;
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        if (age < DraconicCapturePath.END_TICKS) return;

        release(player);
        DamageSource source = new DamageSource(server.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(DAMAGE));
        // The normal death screen uses CombatTracker, not the source argument to die().
        player.getCombatTracker().recordDamage(source, player.getHealth());
        player.setHealth(0);
        player.die(source);
        send(player, DraconicCapturePacket.STOP);
    }

    private static int age(CompoundTag data, long now) {
        return (int) Math.clamp(now - data.getLong("start"), 0, DraconicCapturePath.END_TICKS);
    }

    private static DraconicCapturePath path(CompoundTag data, ServerPlayer player) {
        if (!data.contains("eyeX", Tag.TAG_DOUBLE)) saveEntry(data, player.getEyePosition());
        return new DraconicCapturePath(new Vec3(data.getDouble("x"), data.getDouble("y"), data.getDouble("z")),
                new Vec3(data.getDouble("eyeX"), data.getDouble("eyeY"), data.getDouble("eyeZ")));
    }

    private static void saveEntry(CompoundTag data, Vec3 eye) {
        data.putDouble("eyeX", eye.x);
        data.putDouble("eyeY", eye.y);
        data.putDouble("eyeZ", eye.z);
    }

    private static void release(ServerPlayer player) {
        player.getPersistentData().remove(KEY);
        player.noPhysics = player.isSpectator();
    }

    private static void send(ServerPlayer player, DraconicCapturePacket packet) {
        GTLEnhancedcoreNetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
