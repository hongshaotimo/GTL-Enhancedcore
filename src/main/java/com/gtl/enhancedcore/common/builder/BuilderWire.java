package com.gtl.enhancedcore.common.builder;

import appeng.api.stacks.AEItemKey;
import com.gregtechceu.gtceu.common.block.LampBlock;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.item.BlockItem;

import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

import static com.gtl.enhancedcore.common.builder.BuilderMotion.*;

/** Menu actions use vanilla menu-scoped clicks. Replay can only reopen a nearby observer stream. */
public final class BuilderWire {
    public static final int MAX_WINDOW = 100_000;
    static final int PAGE_SIZE = 1024;
    private static final int WIDE_WINDOW = 4096, NEAR_RADIUS = 160, WIDE_RADIUS = 320;

    /** Actual opening window size (Show.count), not the configured capacity or the remaining tail. */
    public static int observationRadius(int windowSize) { return windowSize >= WIDE_WINDOW ? WIDE_RADIUS : NEAR_RADIUS; }
    private static final String VERSION = "7";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(GTLEnhancedcore.id("builder"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public record Need(AEItemKey material, int count) {
        public Item item() { return material.getItem(); }
        public Component label() {
            var stack = material.toStack();
            var label = stack.getHoverName().copy();
            if (material.getTag() != null && item() instanceof BlockItem b && b.getBlock() instanceof LampBlock) {
                if (LampBlock.isInverted(material.getTag())) label.append(" · ").append(Component.translatable("block.gtceu.lamp.tooltip.inverted"));
                if (!LampBlock.isLightEnabled(material.getTag())) label.append(" · ").append(Component.translatable("block.gtceu.lamp.tooltip.no_light"));
                if (!LampBlock.isBloomEnabled(material.getTag())) label.append(" · ").append(Component.translatable("block.gtceu.lamp.tooltip.no_bloom"));
                label.withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ITEM, new HoverEvent.ItemStackInfo(stack))));
            }
            return label;
        }
    }
    public record Row(Component label, Component detail, int button, boolean selected) {}
    public record View(int menu, Phase phase, int progress, int tempo, int form, Component source, Component status,
                       int page, int pages, int totalTargets, boolean preview, int recover, List<Row> rows) {}
    /** pos is the emitter; arrayX/Z are the center of the whole footprint, arrayY is its top face.
     * count is the actual slot count, placed is the authoritative exclusive completed prefix. */
    public record Show(BlockPos pos, long id, long stamp, long start, Phase phase, Form form,
                       int lift, int capacity, int count, int placed, int total, long firstDepart,
                       int interval, int batch, int travel, ResourceLocation dimension, long stream, boolean open, boolean priming,
                       int waveFirst, int launched, double arrayX, double arrayY, double arrayZ) {}
    /** Registry indices, refill admission ticks for the non-opening suffix, actual departures for a launched prefix. */
    public record Page(BlockPos pos, long id, long stream, int first, long[] targets, int[] stateIds, long[] refill, long[] flown) {}
    private record Replay(BlockPos pos, long id, long stream) {}
    public record NetworkChoice(UUID id, String name, String location, boolean online) {}
    public record Networks(int menu, int page, int pages, UUID bound, Component selection, List<NetworkChoice> entries) {}
    private record BindNetwork(int menu, UUID id) {}
    public record Ghost(BlockPos pos, BlockState state) {}
    public record Preview(BlockPos builder, List<Ghost> ghosts) {}

    private BuilderWire() {}

    public static void register() {
        client(0, View.class, BuilderWire::writeView, BuilderWire::readView,
                view -> com.gtl.enhancedcore.client.builder.BuilderScreen.accept(view));
        client(1, Show.class, BuilderWire::writeShow, BuilderWire::readShow,
                show -> com.gtl.enhancedcore.client.builder.BuilderWindow.accept(show));
        client(2, Preview.class, (p, b) -> {
            b.writeBlockPos(p.builder());
            b.writeCollection(p.ghosts(), (buf, ghost) -> buf.writeBlockPos(ghost.pos()).writeVarInt(Block.getId(ghost.state())));
        }, b -> new Preview(b.readBlockPos(), b.readList(buf -> new Ghost(buf.readBlockPos(), Block.stateById(buf.readVarInt())))),
                preview -> com.gtl.enhancedcore.client.builder.BuilderVfx.accept(preview));
        client(3, Page.class, BuilderWire::writePage, BuilderWire::readPage,
                page -> com.gtl.enhancedcore.client.builder.BuilderWindow.accept(page));
        CHANNEL.messageBuilder(Replay.class, 4, NetworkDirection.PLAY_TO_SERVER)
                .encoder((p, b) -> { b.writeBlockPos(p.pos()); b.writeLong(p.id()); b.writeLong(p.stream()); })
                .decoder(b -> new Replay(b.readBlockPos(), b.readLong(), b.readLong()))
                .consumerMainThread((p, ctx) -> {
                    ServerPlayer player = ctx.get().getSender();
                    BlockPos pos = p.pos();
                    // Do not load a chunk. The run checks its own observer volume and this player's stream.
                    if (player == null) return;
                    var chunk = player.serverLevel().getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                    if (chunk != null && chunk.getBlockEntities().get(pos) instanceof BuilderBlockEntity be)
                        be.replay(player, p.id(), p.stream());
                }).add();
        client(5, Networks.class, (p, b) -> {
            b.writeVarInt(p.menu()); b.writeVarInt(p.page()); b.writeVarInt(p.pages());
            b.writeNullable(p.bound(), FriendlyByteBuf::writeUUID); b.writeComponent(p.selection());
            b.writeCollection(p.entries(), (buf, entry) -> {
                buf.writeUUID(entry.id()); buf.writeUtf(entry.name()); buf.writeUtf(entry.location()); buf.writeBoolean(entry.online());
            });
        }, b -> new Networks(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readNullable(FriendlyByteBuf::readUUID),
                b.readComponent(), b.readList(buf -> new NetworkChoice(buf.readUUID(), buf.readUtf(), buf.readUtf(), buf.readBoolean()))),
                p -> com.gtl.enhancedcore.client.builder.BuilderScreen.accept(p));
        CHANNEL.messageBuilder(BindNetwork.class, 6, NetworkDirection.PLAY_TO_SERVER)
                .encoder((p, b) -> { b.writeVarInt(p.menu()); b.writeUUID(p.id()); })
                .decoder(b -> new BindNetwork(b.readVarInt(), b.readUUID()))
                .consumerMainThread((p, ctx) -> {
                    var player = ctx.get().getSender();
                    if (player != null && player.containerMenu instanceof BuilderMenu menu && menu.containerId == p.menu())
                        menu.bindWireless(player, p.id());
                }).add();
    }

    static void networks(ServerPlayer player, Networks packet) { CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet); }
    public static void bindNetwork(int menu, UUID id) { CHANNEL.sendToServer(new BindNetwork(menu, id)); }

    /** Requests a new observer cursor only; never changes the build or its materials. */
    public static void replay(Show s) { CHANNEL.sendToServer(new Replay(s.pos(), s.id(), s.stream())); }

    private static <T> void client(int id, Class<T> type, BiConsumer<T, FriendlyByteBuf> writer,
                                   Function<FriendlyByteBuf, T> reader, Consumer<T> receiver) {
        CHANNEL.messageBuilder(type, id, NetworkDirection.PLAY_TO_CLIENT).encoder(writer).decoder(reader)
                .consumerMainThread((packet, context) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> receiver.accept(packet))).add();
    }

    static void view(ServerPlayer player, View view) { CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), view); }
    static void preview(ServerPlayer player, Preview view) { CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), view); }
    static void show(ServerPlayer player, Show show) { CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), show); }
    static void page(ServerPlayer player, Page page) { CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), page); }

    private static void writeView(View v, FriendlyByteBuf b) {
        b.writeVarInt(v.menu()); b.writeEnum(v.phase()); b.writeVarInt(v.progress()); b.writeVarInt(v.tempo()); b.writeVarInt(v.form());
        b.writeComponent(v.source()); b.writeComponent(v.status()); b.writeVarInt(v.page()); b.writeVarInt(v.pages());
        b.writeVarInt(v.totalTargets()); b.writeBoolean(v.preview()); b.writeVarInt(v.recover());
        b.writeCollection(v.rows(), (buf, row) -> {
            buf.writeComponent(row.label()); buf.writeComponent(row.detail()); buf.writeVarInt(row.button()); buf.writeBoolean(row.selected());
        });
    }

    private static View readView(FriendlyByteBuf b) {
        return new View(b.readVarInt(), b.readEnum(Phase.class), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readComponent(),
                b.readComponent(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readVarInt(),
                b.readList(buf -> new Row(buf.readComponent(), buf.readComponent(), buf.readVarInt(), buf.readBoolean())));
    }

    private static void writeShow(Show s, FriendlyByteBuf b) {
        b.writeBlockPos(s.pos()); b.writeLong(s.id()); b.writeLong(s.stamp()); b.writeLong(s.start());
        b.writeEnum(s.phase()); b.writeEnum(s.form());
        b.writeVarInt(s.lift()); b.writeVarInt(s.capacity()); b.writeVarInt(s.count());
        b.writeVarInt(s.placed()); b.writeVarInt(s.total()); b.writeLong(s.firstDepart());
        b.writeVarInt(s.interval()); b.writeVarInt(s.batch()); b.writeVarInt(s.travel());
        b.writeResourceLocation(s.dimension()); b.writeLong(s.stream()); b.writeBoolean(s.open()); b.writeBoolean(s.priming());
        b.writeVarInt(s.waveFirst()); b.writeVarInt(s.launched());
        b.writeDouble(s.arrayX()); b.writeDouble(s.arrayY()); b.writeDouble(s.arrayZ());
    }

    private static Show readShow(FriendlyByteBuf b) {
        return new Show(b.readBlockPos(), b.readLong(), b.readLong(), b.readLong(), b.readEnum(Phase.class),
                b.readEnum(Form.class), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                b.readLong(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readResourceLocation(), b.readLong(), b.readBoolean(), b.readBoolean(),
                b.readVarInt(), b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble());
    }

    private static void writePage(Page p, FriendlyByteBuf b) {
        b.writeBlockPos(p.pos()); b.writeLong(p.id()); b.writeLong(p.stream()); b.writeVarInt(p.first());
        int n = p.targets.length;
        b.writeVarInt(n); b.writeLong(p.targets[0]);
        for (int i = 1; i < n; i++) {
            long prev = p.targets[i - 1], cur = p.targets[i];
            delta(b, BlockPos.getX(cur) - BlockPos.getX(prev));
            delta(b, BlockPos.getY(cur) - BlockPos.getY(prev));
            delta(b, BlockPos.getZ(cur) - BlockPos.getZ(prev));
        }
        // Consecutive casing/material bands are a single length + registry index on the wire.
        for (int i = 0, end; i < n; i = end) {
            int state = p.stateIds[i];
            end = i + 1;
            while (end < n && p.stateIds[end] == state) end++;
            b.writeVarInt(end - i); b.writeVarInt(state);
        }
        writeTicks(p.refill, b);
        writeTicks(p.flown, b);
    }

    private static void writeTicks(long[] ticks, FriendlyByteBuf b) {
        b.writeVarInt(ticks.length);
        for (int i = 0, end; i < ticks.length; i = end) {
            long tick = ticks[i];
            end = i + 1;
            while (end < ticks.length && ticks[end] == tick) end++;
            b.writeVarInt(end - i); b.writeVarLong(tick);
        }
    }

    private static void delta(FriendlyByteBuf b, int value) { b.writeVarInt((value << 1) ^ (value >> 31)); }
    private static int delta(FriendlyByteBuf b) { int v = b.readVarInt(); return (v >>> 1) ^ -(v & 1); }
    private static int bounded(FriendlyByteBuf b, int min, int max) {
        int v = b.readVarInt();
        if (v < min || v > max) throw new IllegalArgumentException("Invalid builder page length");
        return v;
    }

    private static Page readPage(FriendlyByteBuf b) {
        var pos = b.readBlockPos(); long id = b.readLong(), stream = b.readLong(); int first = b.readVarInt();
        int n = bounded(b, 1, PAGE_SIZE);
        long[] targets = new long[n]; int[] states = new int[n];
        targets[0] = b.readLong();
        for (int i = 1; i < n; i++) {
            long prev = targets[i - 1];
            targets[i] = BlockPos.asLong(BlockPos.getX(prev) + delta(b), BlockPos.getY(prev) + delta(b), BlockPos.getZ(prev) + delta(b));
        }
        for (int i = 0, end; i < n; i = end) {
            end = i + bounded(b, 1, n - i); Arrays.fill(states, i, end, b.readVarInt());
        }
        return new Page(pos, id, stream, first, targets, states, readTicks(b, n), readTicks(b, n));
    }

    private static long[] readTicks(FriendlyByteBuf b, int max) {
        long[] ticks = new long[bounded(b, 0, max)];
        for (int i = 0, end; i < ticks.length; i = end) {
            end = i + bounded(b, 1, ticks.length - i); Arrays.fill(ticks, i, end, b.readVarLong());
        }
        return ticks;
    }
}
