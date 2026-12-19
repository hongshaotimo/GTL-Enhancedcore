package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Registered once next to the core's other channels. Does not request or force a chunk. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class GateNet {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(GTLEnhancedcore.id("gate"),
            () -> VERSION, VERSION::equals, VERSION::equals);
    private static boolean registered;
    private GateNet() {}
    public static synchronized void register() {
        if (registered) return;
        CHANNEL.registerMessage(0, Message.class, Message::write, Message::read, Message::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        registered = true;
    }
    @SubscribeEvent
    public static void onWatch(ChunkWatchEvent.Watch e) {
        var at=e.getPos();
        for (var gate : DraconicVolumes.of(e.getLevel()).gates()) {
            var p=gate.machine.getPos();
            if (p.getX()>>4!=at.x || p.getZ()>>4!=at.z || !gate.machine.isFormed()) continue;
            CHANNEL.send(PacketDistributor.PLAYER.with(e::getPlayer),
                    new Message(e.getLevel().dimension().location(),p,gate.frame(e.getLevel().getGameTime())));
            // Some clients create GT holders one tick after accepting the chunk.
            gate.watched();
        }
    }
    static void send(MultiblockControllerMachine m, GateFrame frame) {
        if (!(m.getLevel() instanceof ServerLevel level)) return;
        var pos = m.getPos();
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null) CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> chunk),
                new Message(level.dimension().location(), pos, frame));
    }
    public record Message(ResourceLocation level, BlockPos pos, GateFrame data) {
        static void write(Message msg, FriendlyByteBuf b) {
            var f = msg.data();
            b.writeResourceLocation(msg.level()); b.writeBlockPos(msg.pos());
            b.writeLong(f.time()); b.writeBoolean(f.working()); b.writeByte(f.hold());
            b.writeShort(f.charge()); b.writeShort(f.previous());
        }
        static Message read(FriendlyByteBuf b) {
            return new Message(b.readResourceLocation(),b.readBlockPos(),
                    new GateFrame(b.readLong(),b.readBoolean(),b.readUnsignedByte(),b.readUnsignedShort(),b.readUnsignedShort()));
        }
        static void handle(Message message, Supplier<NetworkEvent.Context> source) {
            var ctx = source.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.gtl.enhancedcore.client.renderer.GateClient.receive(message)));
            ctx.setPacketHandled(true);
        }
    }
}
