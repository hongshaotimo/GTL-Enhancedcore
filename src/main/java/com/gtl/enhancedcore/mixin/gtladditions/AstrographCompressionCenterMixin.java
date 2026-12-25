package com.gtl.enhancedcore.mixin.gtladditions;

import com.gtladd.gtladditions.common.machine.multiblock.controller.ArcanicAstrograph;
import com.gtladd.gtladditions.common.machine.trait.AstralArrayCompressionTrait;
import com.gtl.enhancedcore.common.structure.AstrographShell;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = AstralArrayCompressionTrait.class, remap = false)
public abstract class AstrographCompressionCenterMixin {
    @Shadow public abstract ArcanicAstrograph getMachine();

    /** AA-1 sky vertex shader primary galaxy (tag 53) compresses at (-9,22,0).
     *  Apply exactly the same model-origin and basis as AstrographRenderer.
     *  Native collection AABB, cost, recipe progress, output and item filtering are untouched. */
    @Inject(method = "getCompressionCenter()Lnet/minecraft/world/phys/Vec3;",
            at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void enhanced$alignCompressionCenter(CallbackInfoReturnable<Vec3> cir) {
        if (!AstrographShell.enabled()) return;
        var machine = getMachine();
        if (!AstrographShell.ID.equals(machine.getDefinition().getId())) return;
        var pattern = machine.getPattern();
        if (pattern == null || pattern.aisleRepetitions.length != 191) return;
        var a = ((BlockPatternAccessor)(Object)pattern).gtlEnhancedcore$getBlockMatches();
        if (a.length != 191 || a[0].length != 213 || a[0][0].length != 321
                || !a[190][10][160].isController) return;
        var placement = AstrographShell.placement(machine);
        var offset = placement.basis().scale(-1, 1, -1)
                .transformDirection(-9, 22, 0, new Vector3f());
        cir.setReturnValue(placement.center().add(offset.x, offset.y, offset.z));
    }
}
