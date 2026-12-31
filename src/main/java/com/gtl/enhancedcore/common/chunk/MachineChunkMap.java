package com.gtl.enhancedcore.common.chunk;

import com.gtl.enhancedcore.GTLEnhancedcore;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;

/** Only the requester's own team and current 31x31 view. The request contains no coordinates. */
public final class MachineChunkMap {
    private static final int R = 15, SIDE = 31;
    private static final net.minecraftforge.network.simple.SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GTLEnhancedcore.MOD_ID, "machine_land"), () -> "1", "1"::equals, "1"::equals);
    private record Query() {}
    private record View(ResourceLocation id, int x, int z, byte[] grades) {}
    private static View view;
    private static final java.util.Map<net.minecraft.server.level.ServerPlayer, Integer> LAST = new java.util.WeakHashMap<>();

    public static void register() {
        CHANNEL.registerMessage(0, Query.class, (q,b) -> {}, b -> new Query(), (q,s) -> {
            var ctx = s.get();
            var p = ctx.getSender();
            if (p != null) ctx.enqueueWork(() -> {
                int tick = p.server.getTickCount();
                Integer last = LAST.get(p);
                if (last != null && tick - last < 5 || !FTBTeamsAPI.api().isManagerLoaded()) return;
                LAST.put(p,tick);
                var team = FTBTeamsAPI.api().getManager().getTeamForPlayer(p).orElse(null);
                if (team == null) return;
                var center = p.chunkPosition();
                var grades = new byte[SIDE * SIDE];
                var land = MachineLand.existing(p.serverLevel());
                if (land != null) for (int i = 0; i < grades.length; i++)
                    grades[i] = land.grade(team.getTeamId(), ChunkPos.asLong(center.x + i % SIDE - R, center.z + i / SIDE - R));
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new View(p.level().dimension().location(), center.x, center.z, grades));
            });
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, View.class, (v,b) -> {
            b.writeResourceLocation(v.id); b.writeInt(v.x); b.writeInt(v.z); b.writeByteArray(v.grades);
        }, b -> new View(b.readResourceLocation(), b.readInt(), b.readInt(), b.readByteArray(SIDE * SIDE)), (v,s) -> {
            var ctx = s.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> view = v));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    public static void request() {
        view = null;
        CHANNEL.sendToServer(new Query());
    }
    public static int grade(int x, int z) {
        var v = view;
        if (v == null || v.grades.length != SIDE * SIDE) return 0;
        var level = net.minecraft.client.Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(v.id)) return 0;
        int i = x - v.x + R, j = z - v.z + R;
        return i >= 0 && j >= 0 && i < SIDE && j < SIDE ? v.grades[j * SIDE + i] : 0;
    }
    private MachineChunkMap() {}
}
