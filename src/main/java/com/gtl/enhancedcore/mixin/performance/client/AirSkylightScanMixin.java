package com.gtl.enhancedcore.mixin.performance.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChunkSkyLightSources.class)
abstract class AirSkylightScanMixin {
    @Shadow
    private static boolean isEdgeOccluded(BlockGetter level, BlockPos above, BlockState aboveState,
                                           BlockPos below, BlockState belowState) {
        throw new AssertionError();
    }

    @Redirect(method = "findLowestSourceY", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/lighting/ChunkSkyLightSources;isEdgeOccluded(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"), require = 1)
    private boolean enhanced$skipOpenAirEdge(BlockGetter level, BlockPos above, BlockState aboveState,
                                              BlockPos below, BlockState belowState) {
        // Only the canonical air/air edge is known open without querying a block's light and shape.
        return (aboveState != belowState || aboveState != Blocks.AIR.defaultBlockState())
                && isEdgeOccluded(level, above, aboveState, below, belowState);
    }
}
