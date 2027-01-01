package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Optional one-way visual lease. Absent peers continue to use the existing BER/local path.
 * Nothing here registers a block, changes the main protocol, loads chunks or writes the world. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class ShellBridge {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("gtl.enhancedcore.shellBridge"));
    public static final int CAPACITY = 256, RENEW = 32, EXPIRE = 160;
    static final int BATCH = 64;
    private static final String VERSION = "1";
    private static SimpleChannel channel;

    private ShellBridge() {}

    public static synchronized void register() {
        Culture1Snapshots.register();
        Bagua2Snapshots.register();
        NeutronAna2Snapshots.register();
        Elevator22Snapshots.register();
        Mixer1Snapshots.register();
        Syphon1Snapshots.register();
        Aep1Snapshots.register();
        Spc21Snapshots.register();
        Mass1Snapshots.register();
        Stellar2Snapshots.register();
        RiftSnapshots.register();ElementCopySnapshots.register();Scaling2Snapshots.register();Quantum2Snapshots.register();Macro3Snapshots.register();Dt3Snapshots.register();Te1Snapshots.register();
        if (!ENABLED || channel != null) return;
        channel = NetworkRegistry.newSimpleChannel(GTLEnhancedcore.id("shell_view"), () -> VERSION,
                NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));
        channel.registerMessage(0, Delta.class, Delta::write, Delta::read, Delta::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    @SubscribeEvent
    public static void watch(ChunkWatchEvent.Watch e) {
        if (channel == null) return;
        var player = e.getPlayer();
        if (player.connection == null) return;
        var connection = player.connection.connection;
        if (!connection.isMemoryConnection() && !channel.isRemotePresent(connection)) return;
        var pos = e.getPos();
        DraconicVolumes.of(e.getLevel()).views.watch(player.getUUID(), pos.x, pos.z, true);
    }

    @SubscribeEvent
    public static void unwatch(ChunkWatchEvent.UnWatch e) {
        if (channel == null) return;
        var pos = e.getPos();
        DraconicVolumes.of(e.getLevel()).views.watch(e.getPlayer().getUUID(), pos.x, pos.z, false);
    }

    @SubscribeEvent
    public static void shellChunkLoad(net.minecraftforge.event.level.ChunkEvent.Load e) {
        if (channel == null || !(e.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) return;
        long key = e.getChunk().getPos().toLong();
        var server = level.getServer();
        if (server.isSameThread()) DraconicVolumes.of(level).views.loadedChunk(key);
        else server.execute(() -> DraconicVolumes.of(level).views.loadedChunk(key));
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (channel != null && e.getEntity() instanceof ServerPlayer p)
            DraconicVolumes.of(p.serverLevel()).views.forget(p.getUUID());
    }

    static void send(ServerPlayer player, Delta delta) {
        channel.send(PacketDistributor.PLAYER.with(() -> player), delta);
    }

    /** PLAY packets share an ordered connection. A monotonically increasing per-level sequence
     * orders both adds and revocations; the identity disambiguates reuse of a controller position. */
    public record Delta(ResourceLocation dimension, long revision, List<Long> removed, List<ShellImage> updates) {
        public Delta {
            if (revision <= 0 || removed.size() > CAPACITY || updates.size() > BATCH)
                throw new IllegalArgumentException("Invalid shell delta");
            removed = List.copyOf(removed);
            updates = List.copyOf(updates);
        }

        static void write(Delta d, FriendlyByteBuf b) {
            b.writeResourceLocation(d.dimension); b.writeVarLong(d.revision);
            b.writeVarInt(d.removed.size());
            for (long id : d.removed) b.writeVarLong(id);
            b.writeVarInt(d.updates.size());
            for (var image : d.updates) image.write(b);
        }

        static Delta read(FriendlyByteBuf b) {
            var dimension = b.readResourceLocation();
            long revision = b.readVarLong();
            int n = b.readVarInt();
            if (n < 0 || n > CAPACITY) throw new IllegalArgumentException("Too many shell removals");
            var removed = new ArrayList<Long>(n);
            for (int i = 0; i < n; i++) removed.add(b.readVarLong());
            n = b.readVarInt();
            if (n < 0 || n > BATCH) throw new IllegalArgumentException("Too many shell images");
            var updates = new ArrayList<ShellImage>(n);
            for (int i = 0; i < n; i++) updates.add(ShellImage.read(b));
            return new Delta(dimension, revision, removed, updates);
        }

        static void handle(Delta delta, Supplier<NetworkEvent.Context> source) {
            var ctx = source.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.gtl.enhancedcore.client.renderer.ShellClient.receive(delta)));
            ctx.setPacketHandled(true);
        }
    }
}
