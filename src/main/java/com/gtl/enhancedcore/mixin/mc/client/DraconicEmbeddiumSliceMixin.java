package com.gtl.enhancedcore.mixin.mc.client;

import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.world.WorldSlice", remap = false)
public abstract class DraconicEmbeddiumSliceMixin {
    @Shadow @Final public ClientLevel world;
    // Embeddium supplies absolute world positions to getBlockState.

    @Inject(method = "getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"), cancellable = true)
    private void enhancedcore$hideDraconicShell(int x, int y, int z, CallbackInfoReturnable<BlockState> cir) {
        if (DraconicVolumes.of(world).hidden(BlockPos.asLong(x, y, z), cir.getReturnValue())) {
            cir.setReturnValue(Blocks.AIR.defaultBlockState());
        }
    }
}
