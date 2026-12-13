package com.gtl.enhancedcore.common.item;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.item.AstralFlightVisuals;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Consumer;
import java.util.function.Supplier;

public final class AstralFlightNetwork {
    private static final String PROTOCOL = "2";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GTLEnhancedcore.MOD_ID, "astral_regalia"),
            () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    private AstralFlightNetwork() {}

    public static void register() {
        CHANNEL.messageBuilder(CycleSpeed.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((message, buffer) -> {})
                .decoder(buffer -> new CycleSpeed())
                .consumerMainThread((message, context) -> handle(context, AstralFlightController::cycleSpeed)).add();
        CHANNEL.messageBuilder(ToggleVision.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder((message, buffer) -> {})
                .decoder(buffer -> new ToggleVision())
                .consumerMainThread((message, context) -> handle(context, AstralFlightController::toggleVision)).add();
        CHANNEL.messageBuilder(ResetSpeed.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder((message, buffer) -> {})
                .decoder(buffer -> new ResetSpeed())
                .consumerMainThread((message, context) -> handle(context, AstralFlightController::resetSpeed)).add();
        CHANNEL.messageBuilder(BoostIntent.class, 3, NetworkDirection.PLAY_TO_SERVER)
                .encoder((message, buffer) -> buffer.writeBoolean(message.requested()))
                .decoder(buffer -> new BoostIntent(buffer.readBoolean()))
                .consumerMainThread((message, context) -> handle(context,
                        player -> AstralFlightController.setBoostIntent(player, message.requested()))).add();
        CHANNEL.messageBuilder(BoostVisual.class, 4, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((message, buffer) -> {
                    buffer.writeVarInt(message.playerId());
                    buffer.writeBoolean(message.active());
                })
                .decoder(buffer -> new BoostVisual(buffer.readVarInt(), buffer.readBoolean()))
                .consumerMainThread((message, context) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> AstralFlightVisuals.updateRemote(message.playerId(), message.active()))).add();
    }

    public static void requestSpeedCycle() {
        CHANNEL.sendToServer(new CycleSpeed());
    }

    public static void requestVisionToggle() {
        CHANNEL.sendToServer(new ToggleVision());
    }

    public static void requestSpeedReset() {
        CHANNEL.sendToServer(new ResetSpeed());
    }

    public static void sendBoostIntent(boolean requested) {
        CHANNEL.sendToServer(new BoostIntent(requested));
    }

    static void broadcastBoost(ServerPlayer flyer, boolean active) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> flyer), new BoostVisual(flyer.getId(), active));
    }

    static void sendBoost(ServerPlayer observer, ServerPlayer flyer, boolean active) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> observer), new BoostVisual(flyer.getId(), active));
    }

    private static void handle(Supplier<NetworkEvent.Context> supplier, Consumer<ServerPlayer> action) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer sender = context.getSender();
        if (sender != null) action.accept(sender);
        context.setPacketHandled(true);
    }

    private record CycleSpeed() {}

    private record ToggleVision() {}

    private record ResetSpeed() {}

    private record BoostIntent(boolean requested) {}

    private record BoostVisual(int playerId, boolean active) {}
}
