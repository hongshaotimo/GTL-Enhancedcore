package com.gtl.enhancedcore.network;

import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.resources.ResourceLocation;

import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.NetworkDirection;
import java.util.Optional;
import net.minecraftforge.network.simple.SimpleChannel;

/** 主网络通道。任务中继复用 FTB Quests 的提交与领奖请求。 */
public final class GTLEnhancedcoreNetworkHandler {
    public static final GTLEnhancedcoreNetworkHandler INSTANCE = new GTLEnhancedcoreNetworkHandler();
    public static final String PROTOCOL_VERSION = "4";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GTLEnhancedcore.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            v -> v.equals(PROTOCOL_VERSION),
            v -> v.equals(PROTOCOL_VERSION));
    private static boolean initialized;

    private GTLEnhancedcoreNetworkHandler() {
    }

    public static synchronized void init() {
        if (initialized) return;
        CHANNEL.registerMessage(0, C2SClaimReplacementPacket.class,
                C2SClaimReplacementPacket::encode, C2SClaimReplacementPacket::decode, C2SClaimReplacementPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, C2SCircuitEncoderPacket.class,
                C2SCircuitEncoderPacket::encode, C2SCircuitEncoderPacket::decode, C2SCircuitEncoderPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, ConfigFilePackets.Request.class,
                ConfigFilePackets.Request::encode, ConfigFilePackets.Request::decode, ConfigFilePackets.Request::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(3, ConfigFilePackets.Response.class,
                ConfigFilePackets.Response::encode, ConfigFilePackets.Response::decode, ConfigFilePackets.Response::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, DraconicCapturePacket.class,
                DraconicCapturePacket::encode, DraconicCapturePacket::decode, DraconicCapturePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        initialized = true;
        GTLEnhancedcore.LOGGER.debug("GTL-Enhancedcore network handler initialized");
    }
}
