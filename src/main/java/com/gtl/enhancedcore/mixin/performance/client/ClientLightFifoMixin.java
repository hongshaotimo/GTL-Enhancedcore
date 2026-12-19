package com.gtl.enhancedcore.mixin.performance.client;

import com.gtl.enhancedcore.client.performance.ClientLightFifo;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.BlockLightEngine;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.level.lighting.SkyLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Leave the engine's two private final writes and all propagation work intact. */
@Mixin(LightEngine.class)
abstract class ClientLightFifoMixin implements ClientLightFifo.Owner {
    @Unique private ClientLightFifo enhancedcore$firstOwned;
    @Unique private ClientLightFifo enhancedcore$secondOwned;

    // The two no-arg allocations survive reobfuscation; Mojmap FIELD slice names do not.
    // Capture constructor argument 0, not this.chunkSource: it is assigned after both queues.
    @ModifyExpressionValue(
            method = "<init>(Lnet/minecraft/world/level/chunk/LightChunkGetter;Lnet/minecraft/world/level/lighting/LayerLightSectionStorage;)V",
            at = {
                    @At(value = "NEW", target = "()Lit/unimi/dsi/fastutil/longs/LongArrayFIFOQueue;", ordinal = 0, remap = false),
                    @At(value = "NEW", target = "()Lit/unimi/dsi/fastutil/longs/LongArrayFIFOQueue;", ordinal = 1, remap = false)
            },
            require = 0, expect = 2, allow = 2)
    private LongArrayFIFOQueue enhancedcore$retainClientFifo(LongArrayFIFOQueue original, LightChunkGetter owner) {
        if (owner == null || owner.getClass() != ClientChunkCache.class) return original;
        Class<?> engine = getClass();
        if (engine != BlockLightEngine.class && engine != SkyLightEngine.class) return original;
        var client = Minecraft.getInstance();
        if (client == null || !client.isSameThread() || enhancedcore$secondOwned != null) return original;

        var queue = ClientLightFifo.replaceExact(original);
        if (queue == null) return original;
        if (enhancedcore$firstOwned == null) enhancedcore$firstOwned = queue;
        else enhancedcore$secondOwned = queue;
        return queue;
    }

    @Override
    public void enhancedcore$finishLightFifoTick() {
        if (enhancedcore$firstOwned != null) enhancedcore$firstOwned.finishTick();
        if (enhancedcore$secondOwned != null) enhancedcore$secondOwned.finishTick();
    }
}
