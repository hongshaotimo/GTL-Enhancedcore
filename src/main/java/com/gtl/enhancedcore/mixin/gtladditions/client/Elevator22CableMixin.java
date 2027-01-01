// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.mixin.gtladditions.client;

import com.gtl.enhancedcore.client.renderer.Elevator22Renderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    targets = {"com.gtladd.gtladditions.client.render.machine.elevator.SpaceElevatorCableRenderer"},
    remap = false
)
public abstract class Elevator22CableMixin {
    @Inject(
        method = {"enqueue"},
        at = {@At("HEAD")},
        cancellable = true,
        require = 1
    )
    private void enhanced$replaceOnlyMkIICable(BlockEntity holder, double x, double y, double z, int length, double ticks, CallbackInfo ci) {
        if (Elevator22Renderer.replacesCable(holder)) {
            ci.cancel();
        }
    }
}
