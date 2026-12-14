package com.gtl.enhancedcore.mixin.performance.client;

import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;

/** Applies the packet-only compatibility change after the VoxelRegion adapter's methods are merged. */
@Mixin(value = LevelChunkSection.class, priority = 800)
abstract class VoxelRegionPacketStatsMixin {}
