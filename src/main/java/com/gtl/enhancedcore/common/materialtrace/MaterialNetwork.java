package com.gtl.enhancedcore.common.materialtrace;

import appeng.api.stacks.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;

/** The existing order channel and action bits remain unchanged. Decode keys only on the logical thread. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MaterialNetwork {
    private static final int MAX_REQUEST = 4096;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            GTLEnhancedcore.id("material_trace"), () -> "2", "2"::equals, "2"::equals);
    private record Intent(byte[] bytes) {}
    private record Reply(byte[] bytes) {}
    private static final Map<ServerPlayer,Rate> rates = new WeakHashMap<>();
    private static final class Rate { long second; int requests; long last; }
    static long packets, bytes;
    private MaterialNetwork() {}
    private static byte[] bounded(FriendlyByteBuf b, int limit) {
        if (b.readableBytes() > limit) { b.skipBytes(b.readableBytes()); return new byte[0]; }
        byte[] bytes = new byte[b.readableBytes()];
        b.readBytes(bytes);
        return bytes;
    }
    @SubscribeEvent public static void register(FMLCommonSetupEvent event) {
        CHANNEL.registerMessage(0, Intent.class, (v,b) -> b.writeBytes(v.bytes),
                b -> new Intent(bounded(b, MAX_REQUEST)), (v,ctx) -> {
                    var c = ctx.get();
                    var viewer = c.getSender();
                    if (viewer != null && v.bytes.length != 0) c.enqueueWork(() -> receive(viewer, v.bytes));
                    c.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, Reply.class, (v,b) -> b.writeBytes(v.bytes),
                b -> new Reply(bounded(b, LIMIT)), (v,ctx) -> {
                    var c = ctx.get();
                    if (v.bytes.length != 0) c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                        var b = new FriendlyByteBuf(Unpooled.wrappedBuffer(v.bytes));
                        try {
                            var view = MaterialView.read(b);
                            if (!b.isReadable()) com.gtl.enhancedcore.client.materialtrace.MaterialClient.update(view);
                        } catch (RuntimeException invalid) { /* Never apply part of an invalid page. */ }
                        finally { b.release(); }
                    }));
                    c.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    private static void receive(ServerPlayer p, byte[] data) {
        var rate = rates.computeIfAbsent(p, k -> new Rate());
        long second = MaterialTracker.now() / 1000;
        if (rate.second != second) { rate.second = second; rate.requests = 0; }
        if (++rate.requests > 24) return;
        var b = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
        try {
            int menu = b.readVarInt();
            long session = b.readLong(), rev = b.readLong(), sequence = b.readLong();
            if (menu != p.containerMenu.containerId || sequence <= rate.last || sequence > Integer.MAX_VALUE || rev < 0) return;
            var op = b.readEnum(Op.class);
            long value = b.readLong();
            int option = b.readInt();
            long trace = 0, traceRev = 0, ref = 0;
            AEKey key = null;
            if (op == Op.OPEN) {
                trace = b.readLong(); traceRev = b.readLong(); ref = b.readLong();
                var tag = b.readNbt(new net.minecraft.nbt.NbtAccounter(16384));
                if (tag == null || tag.sizeInBytes() > 16384) return;
                key = AEKey.fromTagGeneric(tag);
                if (!valid(key) || !tag.equals(key.toTagGeneric())) return;
            }
            if (b.isReadable()) return;
            rate.last = sequence;
            try { MaterialSessions.request(p, new Request(menu, session, rev, sequence, op, value, option, trace, traceRev, ref, key)); }
            catch (RuntimeException unavailable) {
                if (op == Op.OPEN) error(p, 0, sequence, "expired");
                else MaterialSessions.failed(p);
            }
        } catch (RuntimeException invalid) { /* Ignore malformed input without touching a current session. */ }
        finally { b.release(); }
    }
    static boolean valid(AEKey key) {
        return (key instanceof AEItemKey || key instanceof AEFluidKey) && key.toTagGeneric().sizeInBytes() <= 16384;
    }
    public static boolean request(Request r) {
        var b = new FriendlyByteBuf(Unpooled.buffer(128, MAX_REQUEST));
        try {
            b.writeVarInt(r.menu()).writeLong(r.session()).writeLong(r.revision()).writeLong(r.sequence());
            b.writeEnum(r.op());
            b.writeLong(r.value()).writeInt(r.option());
            if (r.op() == Op.OPEN) {
                if (!valid(r.key())) return false;
                b.writeLong(r.trace()).writeLong(r.traceRevision()).writeLong(r.ref());
                b.writeNbt(r.key().toTagGeneric());
            }
            CHANNEL.sendToServer(new Intent(bounded(b, MAX_REQUEST)));
            return true;
        } catch (RuntimeException invalid) { return false; }
        finally { b.release(); }
    }
    static void send(ServerPlayer p, MaterialView view) {
        var b = new FriendlyByteBuf(Unpooled.buffer(512, LIMIT));
        try {
            MaterialView.write(view, b);
            var packet = bounded(b, LIMIT);
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Reply(packet));
            packets++;
            bytes += packet.length;
        } finally { b.release(); }
    }
    static void error(ServerPlayer viewer, long id, long seq, String reason) {
        send(viewer, new MaterialView(viewer.containerMenu.containerId, id, seq, Long.MAX_VALUE, MaterialTracker.now(),
                new Data(null, 0, Tab.CHOOSE, 1, false, false, -1, false, tr(reason), tr("select_hint"),
                        -1, -1, 0, false, false, List.of())));
    }
    static void clear() { rates.clear(); }
}
