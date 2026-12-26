package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.throne.ThroneFrame;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Registered once next to the core's other channels. Does not request or force a chunk. */
public final class ThroneNet {
    private static final String VERSION = "2";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(GTLEnhancedcore.id("throne"),
            () -> VERSION, VERSION::equals, VERSION::equals);
    private static boolean registered;
    private ThroneNet() {}
    public static synchronized void register() {
        if (registered) return;
        CHANNEL.registerMessage(0, Message.class, Message::write, Message::read, Message::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, Screening.class, Screening::write, Screening::read, Screening::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        registered = true;
    }
    static void play(ServerPlayer player, UUID reward) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new Screening(player.level().dimension().location(), reward));
    }
    /** Only the server can start the film. No inventory action or video bytes cross this channel. */
    public record Screening(ResourceLocation level, UUID reward) {
        static void write(Screening message, FriendlyByteBuf buf) {
            buf.writeResourceLocation(message.level);
            buf.writeUUID(message.reward);
        }
        static Screening read(FriendlyByteBuf buf) {
            return new Screening(buf.readResourceLocation(), buf.readUUID());
        }
        static void handle(Screening message, Supplier<NetworkEvent.Context> source) {
            var ctx = source.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.gtl.enhancedcore.client.afterlight.Afterlight.play(message)));
            ctx.setPacketHandled(true);
        }
    }
    static void send(MultiblockControllerMachine m, int kind, ThroneFrame frame) {
        if (!(m.getLevel() instanceof ServerLevel level)) return;
        var pos = m.getPos();
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null) CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> chunk),
                new Message(level.dimension().location(), pos, kind, frame));
    }
    public record Message(ResourceLocation level, BlockPos pos, int kind, ThroneFrame data) {
        static void write(Message msg, FriendlyByteBuf b) {
            var f = msg.data();
            b.writeResourceLocation(msg.level()); b.writeBlockPos(msg.pos()); b.writeByte(msg.kind());
            b.writeLong(f.time()); b.writeLong(f.start()); b.writeLong(f.until());
            b.writeLong(f.seats()); b.writeShort(f.active()); b.writeLong(f.flashes());
            b.writeBoolean(f.full()); b.writeBoolean(f.ready()); b.writeByte(f.seals());
            b.writeShort(f.rite()); b.writeBoolean(f.ticking());
        }
        static Message read(FriendlyByteBuf b) {
            return new Message(b.readResourceLocation(), b.readBlockPos(), b.readUnsignedByte(),
                new ThroneFrame(b.readLong(), b.readLong(), b.readLong(), b.readLong(), b.readUnsignedShort(),
                        b.readLong(), b.readBoolean(), b.readBoolean(), b.readUnsignedByte(), b.readShort(), b.readBoolean()));
        }
        static void handle(Message message, Supplier<NetworkEvent.Context> source) {
            var ctx = source.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.gtl.enhancedcore.client.renderer.ThroneClient.receive(message)));
            ctx.setPacketHandled(true);
        }
    }
}
