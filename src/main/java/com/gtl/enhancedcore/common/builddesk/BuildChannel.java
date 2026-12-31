package com.gtl.enhancedcore.common.builddesk;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.builddesk.DeskScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BuildChannel {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GTLEnhancedcore.MOD_ID, "build_desk"), () -> "1", "1"::equals, "1"::equals);
    private record Page(CompoundTag data) {}
    private record Click(long token, int index, String input) {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(Page.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((p,b) -> b.writeNbt(p.data)).decoder(b -> new Page(b.readNbt()))
                .consumerMainThread((p,c) -> DeskScreen.accept(p.data)).add();
        CHANNEL.messageBuilder(Click.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder((p,b) -> { b.writeLong(p.token); b.writeVarInt(p.index); b.writeUtf(p.input, 40); })
                .decoder(b -> new Click(b.readLong(), b.readVarInt(), b.readUtf(40)))
                .consumerMainThread((p,c) -> BuildDesk.click(c.get().getSender(),p.token,p.index,p.input)).add();
    }

    static void send(ServerPlayer player, CompoundTag data) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Page(data));
    }

    public static void click(long token, int index, String input) {
        CHANNEL.sendToServer(new Click(token, index, input));
    }
}
