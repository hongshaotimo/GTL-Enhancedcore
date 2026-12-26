package com.gtl.enhancedcore.mixin.mc;

import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class DraconicBlockCollisionsMixin {
    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void enhancedcore$cachedCollision(BlockGetter world, BlockPos pos, CallbackInfoReturnable<VoxelShape> cir) {
        if (world instanceof Level level) {
            var state = (BlockState) (Object) this;
            var volumes = DraconicVolumes.of(level);
            // The two paths share shape(pos, state, includeModelInAir). The extra
            // contact layers only contribute inside air. For an occupied cell,
            // keep all hidden casing/press overrides without entering every
            // machine's air callback twice per block notification.
            var shape = state.isAir() ? volumes.collision(pos, state) : volumes.outline(pos, state);
            if (shape != null) cir.setReturnValue(shape);
        }
    }

    @Inject(method = {"getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            "getVisualShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;"},
            at = @At("HEAD"), cancellable = true)
    private void enhancedcore$contextualCollision(BlockGetter world, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        enhancedcore$cachedCollision(world, pos, cir);
    }

    @Inject(method = "getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void enhancedcore$modelOutline(BlockGetter world, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        if (world instanceof Level level) {
            var shape = DraconicVolumes.of(level).outline(pos, (BlockState) (Object) this);
            if (shape != null) cir.setReturnValue(shape);
        }
    }

    @Inject(method = "isViewBlocking", at = @At("HEAD"), cancellable = true)
    private void enhancedcore$skipHiddenCasingOverlay(BlockGetter world, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (world instanceof Level level && DraconicVolumes.of(level).hidden(pos.asLong(), (BlockState) (Object) this))
            cir.setReturnValue(false);
    }
}
