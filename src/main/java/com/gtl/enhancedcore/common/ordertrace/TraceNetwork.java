package com.gtl.enhancedcore.common.ordertrace;

import com.gtl.enhancedcore.GTLEnhancedcore;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

/** Deliberately separate from Plus' remote_provider snapshot and AE's incremental status packets. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TraceNetwork {
    private TraceNetwork() {}
    private static final int LIMIT = 196608;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            GTLEnhancedcore.id("order_trace"), () -> "1", "1"::equals, "1"::equals);

    public record Request(int menu, long session, long ref, int action) {}
    public record Response(int menu, long session, int action, int slot, long lease, Component error) {}
    private record Payload(byte[] bytes) {}
    private record Notice() {}

    @SubscribeEvent public static void register(FMLCommonSetupEvent event) {
        CHANNEL.registerMessage(0, Payload.class, (p, b) -> b.writeByteArray(p.bytes),
                b -> new Payload(b.readByteArray(LIMIT)), (p, ctx) -> {
                    var context = ctx.get();
                    context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                        var buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(p.bytes));
                        try {
                            var result = TraceView.read(buffer, com.gtl.enhancedcore.client.ordertrace.TraceClient.previous());
                            if (result != null && !buffer.isReadable()) com.gtl.enhancedcore.client.ordertrace.TraceClient.update(result);
                        } finally { buffer.release(); }
                    }));
                    context.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, Notice.class, (n, b) -> {}, b -> new Notice(), (n, ctx) -> {
            var context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.gtl.enhancedcore.client.ordertrace.TraceClient.notice()));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, Request.class, (p, b) -> {
            b.writeVarInt(p.menu); b.writeLong(p.session); b.writeLong(p.ref); b.writeByte(p.action);
        }, b -> new Request(b.readVarInt(), b.readLong(), b.readLong(), b.readUnsignedByte()), (p, ctx) -> {
            var context = ctx.get();
            var sender = context.getSender();
            if (sender != null) context.enqueueWork(() -> TraceSessions.act(sender, p));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, Response.class, (p, b) -> {
            b.writeVarInt(p.menu); b.writeLong(p.session); b.writeByte(p.action);
            b.writeVarInt(p.slot); b.writeLong(p.lease); b.writeNullable(p.error, FriendlyByteBuf::writeComponent);
        }, b -> new Response(b.readVarInt(), b.readLong(), b.readUnsignedByte(), b.readVarInt(),
                b.readLong(), b.readNullable(FriendlyByteBuf::readComponent)), (p, ctx) -> {
            var context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.gtl.enhancedcore.client.ordertrace.TraceClient.reply(p)));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static TraceView send(ServerPlayer player, TraceView v, TraceView previous) {
        for (;;) {
            var b = new FriendlyByteBuf(Unpooled.buffer(1024, LIMIT));
            try {
                TraceView.write(v, previous, b);
                var data = new byte[b.readableBytes()];
                b.readBytes(data);
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Payload(data));
                return v;
            } catch (IndexOutOfBoundsException tooLarge) {
                previous = null;
                if (v.issues().isEmpty() && v.cpus().isEmpty() && v.product() == null) return null;
                var issues = v.issues().subList(0, v.issues().size() / 2);
                v = new TraceView(v.menu(), v.session(), v.revision(), v.selected(), v.order(),
                        issues.isEmpty() ? null : v.product(), issues.isEmpty() ? Map.of() : v.cpus(), issues, true, false);
            } finally { b.release(); }
        }
    }
    static void respond(ServerPlayer player, Response response) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), response);
    }
    static void notice(ServerPlayer player) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Notice());
    }
    public static void request(int menu, long session, long ref, int action) {
        CHANNEL.sendToServer(new Request(menu, session, ref, action));
    }
}
