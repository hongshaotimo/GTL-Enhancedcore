package com.gtl.enhancedcore.mixin.mc.client;

import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RenderChunkRegion.class)
public abstract class DraconicChunkRenderMixin {
    @Shadow @Final protected Level level;

    @Inject(method = "getBlockState", at = @At("RETURN"), cancellable = true)
    private void enhancedcore$hideDraconicShell(BlockPos pos, CallbackInfoReturnable<BlockState> cir) {
        if (DraconicVolumes.of(level).hidden(pos.asLong(), cir.getReturnValue())) cir.setReturnValue(Blocks.AIR.defaultBlockState());
    }
}
