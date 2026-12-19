package com.gtl.enhancedcore.client.performance;

import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.LightLayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Reclaim only an empty, idle queue on the same client thread. No global world or queue refs. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class ClientLightFifoLifetime {
    private ClientLightFifoLifetime() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level == null || !client.isSameThread()) return;
        var chunks = level.getChunkSource();
        if (chunks.getClass() != ClientChunkCache.class) return;
        var light = chunks.getLightEngine();
        var block = light.getLayerListener(LightLayer.BLOCK);
        var sky = light.getLayerListener(LightLayer.SKY);
        if (block instanceof ClientLightFifo.Owner owner) owner.enhancedcore$finishLightFifoTick();
        if (sky != block && sky instanceof ClientLightFifo.Owner owner) owner.enhancedcore$finishLightFifoTick();
    }
}
