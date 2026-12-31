package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.ReviewData.*;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** The server owns the scan, candidate identities, destination and all writes. */
public final class ReviewNetwork {
    private static final String VERSION = "4";
    private static final SimpleChannel WIRE = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GTLEnhancedcore.MOD_ID, "process_review"), () -> VERSION,
            VERSION::equals, VERSION::equals);
    static final int BATCH = 48;
    static final int MAX_LINES = 512;

    private ReviewNetwork() {}

    public static void register() {
        WIRE.registerMessage(0, Request.class, (v, b) -> {
            b.writeLong(v.session()); b.writeEnum(v.action()); b.writeVarInt(v.index()); b.writeVarInt(v.choice());
        }, b -> new Request(b.readLong(), b.readEnum(Action.class), b.readVarInt(), b.readVarInt()), (v, ctx) -> {
            var context = ctx.get();
            var player = context.getSender();
            if (player != null) context.enqueueWork(() -> ReviewScanner.request(player, v));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        WIRE.registerMessage(1, Report.class, ReviewNetwork::writeReport, ReviewNetwork::readReport, (v, ctx) -> {
            var context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.gtl.enhancedcore.client.processreview.ReviewScreen.receive(v)));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        WIRE.registerMessage(2, Detail.class, (v, b) -> {
            b.writeLong(v.session()); b.writeVarInt(v.index()); b.writeVarInt(v.choice());
            writeRoute(b, v.current()); writeRoute(b, v.candidate());
        }, b -> new Detail(b.readLong(), b.readVarInt(), b.readVarInt(), readRoute(b), readRoute(b)), (v, ctx) -> {
            var context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.gtl.enhancedcore.client.processreview.ReviewScreen.receive(v)));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        WIRE.registerMessage(3, FillData.Command.class, FillData.Command::write, FillData.Command::read, (v, ctx) -> {
            var context = ctx.get();
            var player = context.getSender();
            if (player != null) context.enqueueWork(() -> ReviewScanner.fill(player, v));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        WIRE.registerMessage(4, FillData.Update.class, FillData.Update::write, FillData.Update::read, (v, ctx) -> {
            var context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.gtl.enhancedcore.client.processreview.ReviewScreen.receive(v)));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        WIRE.registerMessage(5, RetireData.Command.class, RetireData.Command::write, RetireData.Command::read, (v, ctx) -> {
            var context=ctx.get();
            var player=context.getSender();
            if (player!=null) context.enqueueWork(()->ReviewScanner.retire(player,v));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        WIRE.registerMessage(6, RetireData.Update.class, RetireData.Update::write, RetireData.Update::read, (v, ctx) -> {
            var context=ctx.get();
            context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.gtl.enhancedcore.client.processreview.ReviewScreen.receive(v)));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        WIRE.registerMessage(7, PatternQuery.Request.class, PatternQuery.Request::write, PatternQuery.Request::read, (v,ctx)->{
            var context=ctx.get();
            var player=context.getSender();
            if (player!=null) context.enqueueWork(()->PatternLookup.request(player,v));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        WIRE.registerMessage(8, PatternQuery.Response.class, PatternQuery.Response::write, PatternQuery.Response::read, (v,ctx)->{
            var context=ctx.get();
            context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.gtl.enhancedcore.client.processreview.PatternCards.receive(v)));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        WIRE.registerMessage(9, CatalystData.Command.class, CatalystData.Command::write, CatalystData.Command::read, (v,ctx)->{
            var context=ctx.get();
            var player=context.getSender();
            if (player!=null) context.enqueueWork(()->ReviewScanner.catalysts(player,v));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        WIRE.registerMessage(10, CatalystData.Update.class, CatalystData.Update::write, CatalystData.Update::read, (v,ctx)->{
            var context=ctx.get();
            context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.gtl.enhancedcore.client.processreview.ReviewScreen.receive(v)));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    static void send(ServerPlayer player, Object message) {
        WIRE.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void send(Request request) { WIRE.sendToServer(request); }
    public static void send(FillData.Command request) { WIRE.sendToServer(request); }
    public static void send(RetireData.Command request) { WIRE.sendToServer(request); }
    public static void send(PatternQuery.Request request) { WIRE.sendToServer(request); }
    public static void send(CatalystData.Command request) { WIRE.sendToServer(request); }

    static void icon(FriendlyByteBuf b, IconKey v) {
        b.writeUtf(v.id(), 512); b.writeBoolean(v.fluid()); b.writeVarInt(v.circuit() + 1); b.writeInt(v.variant());
    }
    static IconKey icon(FriendlyByteBuf b) {
        return new IconKey(b.readUtf(512), b.readBoolean(), b.readVarInt() - 1, b.readInt());
    }
    static int count(FriendlyByteBuf b, int max) {
        int n = b.readVarInt();
        if (n < 0 || n > max) throw new IllegalArgumentException("Invalid process terminal page size");
        return n;
    }

    private static void writeReport(Report v, FriendlyByteBuf b) {
        b.writeLong(v.session()); b.writeBoolean(v.open()); b.writeEnum(v.phase()); b.writeUtf(v.target(), 512);
        b.writeNullable(v.anchor(), FriendlyByteBuf::writeBlockPos);
        b.writeVarInt(v.providers()); b.writeVarInt(v.skipped()); b.writeVarInt(v.count()); b.writeVarInt(v.progress());
        b.writeVarInt(v.rows().size());
        for (Row r : v.rows()) {
            b.writeVarInt(r.index()); icon(b, r.icon()); b.writeVarLong(r.amount());
            b.writeUtf(r.provider(), 160); b.writeUtf(r.dimension(), 512); b.writeBlockPos(r.pos()); b.writeByte(r.side());
            b.writeVarInt(r.slot()); b.writeEnum(r.state()); b.writeVarInt(r.copies()); b.writeVarInt(r.group());
            b.writeVarInt(r.choices()); b.writeVarInt(r.connected()); b.writeVarInt(r.catalysts());
        }
    }

    private static Report readReport(FriendlyByteBuf b) {
        long id = b.readLong(); boolean open = b.readBoolean(); Phase phase = b.readEnum(Phase.class);
        String target = b.readUtf(512); var anchor = b.readNullable(FriendlyByteBuf::readBlockPos);
        int providers = b.readVarInt(), skipped = b.readVarInt(), count = b.readVarInt(), progress = b.readVarInt();
        int size = count(b, BATCH);
        List<Row> rows = new ArrayList<>(size);
        for (int i = 0; i < size; i++) rows.add(new Row(b.readVarInt(), icon(b), b.readVarLong(), b.readUtf(160),
                b.readUtf(512), b.readBlockPos(), b.readByte(), b.readVarInt(), b.readEnum(State.class),
                b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt()));
        return new Report(id, open, phase, target, anchor, providers, skipped, count, progress, List.copyOf(rows));
    }

    private static void writeRoute(FriendlyByteBuf b, Route r) {
        b.writeBoolean(r != null);
        if (r == null) return;
        b.writeUtf(r.id(), 512); b.writeUtf(r.type(), 512); b.writeUtf(r.machine(), 512);
        b.writeLong(r.eut()); b.writeVarInt(r.ticks()); b.writeVarLong(r.yield());
        b.writeBoolean(r.chance()); b.writeBoolean(r.special()); b.writeVarInt(r.materials().size());
        for (Material m : r.materials()) {
            icon(b, m.icon()); b.writeVarLong(m.amount()); b.writeEnum(m.section()); b.writeEnum(m.supply());
            b.writeVarInt(m.chance()); b.writeVarInt(m.maxChance()); b.writeBoolean(m.alternatives());
        }
    }
    private static Route readRoute(FriendlyByteBuf b) {
        if (!b.readBoolean()) return null;
        String id = b.readUtf(512), type = b.readUtf(512), machine = b.readUtf(512);
        long eut = b.readLong(); int ticks = b.readVarInt(); long yield = b.readVarLong();
        boolean chance = b.readBoolean(), special = b.readBoolean();
        int size = count(b, MAX_LINES);
        List<Material> materials = new ArrayList<>(size);
        for (int i = 0; i < size; i++) materials.add(new Material(icon(b), b.readVarLong(), b.readEnum(Section.class),
                b.readEnum(Supply.class), b.readVarInt(), b.readVarInt(), b.readBoolean()));
        return new Route(id, type, machine, eut, ticks, yield, chance, special, List.copyOf(materials));
    }
}
