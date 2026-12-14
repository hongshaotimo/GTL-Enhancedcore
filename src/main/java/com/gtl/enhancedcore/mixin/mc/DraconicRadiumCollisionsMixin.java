package com.gtl.enhancedcore.mixin.mc;

import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/** Radium skips empty chunk sections; only use the voxel-aware vanilla iterator near formed models. */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.lithium.common.entity.LithiumEntityCollisions", remap = false)
public abstract class DraconicRadiumCollisionsMixin {
    @Inject(method = "getBlockCollisions", at = @At("HEAD"), cancellable = true)
    private static void enhancedcore$modelSweep(Level level, Entity entity, AABB box, CallbackInfoReturnable<List<VoxelShape>> cir) {
        if (DraconicVolumes.of(level).intersects(box)) {
            var shapes = new ArrayList<VoxelShape>();
            level.getBlockCollisions(entity, box).forEach(shapes::add);
            cir.setReturnValue(shapes);
        }
    }

    @Inject(method = "doesBoxCollideWithBlocks", at = @At("HEAD"), cancellable = true)
    private static void enhancedcore$modelIntersection(Level level, Entity entity, AABB box, CallbackInfoReturnable<Boolean> cir) {
        if (DraconicVolumes.of(level).intersects(box)) cir.setReturnValue(level.getBlockCollisions(entity, box).iterator().hasNext());
    }

    @Inject(method = "getCollisionShapeBelowEntity", at = @At("HEAD"), cancellable = true)
    private static void enhancedcore$skipNativeFloorShortcut(Level level, Entity entity, AABB box, CallbackInfoReturnable<VoxelShape> cir) {
        if (DraconicVolumes.of(level).intersects(box)) cir.setReturnValue(null);
    }
}
