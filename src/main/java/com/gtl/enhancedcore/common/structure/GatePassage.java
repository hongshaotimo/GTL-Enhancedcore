package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.mixin.mc.GateTeleportAccessor;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.gtlcore.gtlcore.utils.MachineUtil;

/** Per-formed-gate history. Only consecutive paid movement samples can sweep through the portal. */
final class GatePassage {
    private record Sample(long tick, int teleport, Vec3 local, boolean touching) {}
    private final Int2ObjectOpenHashMap<Sample> samples = new Int2ObjectOpenHashMap<>();

    void tick(ServerLevel level, ResourceKey<Level> destination, GateShell.Layout layout,
              GateRig.Aperture opening, double travel) {
        long tick = level.getGameTime();
        samples.values().removeIf(sample -> sample.tick < tick - 1);
        var p = layout.placement();
        // getPlayers takes a snapshot. Teleporting can remove multiple players from level.players().
        var players = level.getPlayers(player -> player.isAlive() && !player.isSpectator()
                && !player.isChangingDimension() && player.connection != null && layout.bounds().contains(player.position()));
        for (var player : players) {
            int id = player.getId();
            int sequence = ((GateTeleportAccessor) player.connection).enhanced$teleportSequence();
            var old = samples.get(id);
            if (old != null && old.tick == tick) continue;
            if (old != null && old.teleport != sequence) old = null;

            // Subtract the world origin in double precision before projecting onto the gate axes.
            var delta = player.getBoundingBox().getCenter().subtract(p.center());
            var here = new Vec3(along(delta, p.x()), along(delta, p.y()), along(delta, p.z()) - opening.plane());
            boolean touching = touches(opening, travel, player.getBbWidth() / 2, player.getBbHeight() / 2,
                    old == null ? null : old.local, here);
            samples.put(id, new Sample(tick, sequence, here, touching));
            if (!touching) continue;
            if (!MachineUtil.hasFullArmorSet(player)) {
                if (old == null || !old.touching || tick % 20 == 0) {
                    player.displayClientMessage(Component.translatable("message.gtlcore.equipment_incompatible_dimension"), true);
                }
                continue;
            }
            var target = level.getServer().getLevel(destination);
            if (target != null && target != level) {
                player.teleportTo(target, 0, 1, 0, player.getYRot(), player.getXRot());
            }
        }
    }

    private static double along(Vec3 v, BlockPos axis) {
        return v.x * axis.getX() + v.y * axis.getY() + v.z * axis.getZ();
    }

    static boolean touches(GateRig.Aperture opening, double travel, double radius, double halfHeight,
                           Vec3 previous, Vec3 here) {
        // Walk into either face, or fly through the entire sheet between server ticks.
        if (Math.abs(here.z) <= radius && opening.inside(here.x, here.y - halfHeight, here.y + halfHeight, radius, travel)) {
            return true;
        }
        if (previous == null || previous.z * here.z >= 0) return false;
        var hit = previous.lerp(here, previous.z / (previous.z - here.z));
        return opening.inside(hit.x, hit.y - halfHeight, hit.y + halfHeight, radius, travel);
    }
}
