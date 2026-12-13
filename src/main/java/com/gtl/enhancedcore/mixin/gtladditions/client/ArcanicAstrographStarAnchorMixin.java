package com.gtl.enhancedcore.mixin.gtladditions.client;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.CelestialEffectAnchors;
import com.gtladd.gtladditions.api.client.scene.SceneFrame;
import com.gtladd.gtladditions.client.render.machine.ArcanicAstrographStarRenderer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** The deferred star uses the same chamber centre as the orbit and collection area. */
@Mixin(value = ArcanicAstrographStarRenderer.class, remap = false)
public abstract class ArcanicAstrographStarAnchorMixin {
    @WrapOperation(method = "submit", at = @At(value = "NEW", target =
            "(DDDD)Lcom/gtladd/gtladditions/client/render/machine/ArcanicAstrographStarRenderer$Star;"), require = 1)
    @Coerce
    private Object enhancedcore$blueprintCenter(double x, double y, double z, double tick, Operation<Object> original,
            SceneFrame frame, BlockEntity blockEntity) {
        var machine = (MultiblockControllerMachine) ((IMachineBlockEntity) blockEntity).getMetaMachine();
        var center = Vec3.atLowerCornerOf(blockEntity.getBlockPos()).add(CelestialEffectAnchors.astrograph(machine));
        return original.call(center.x, center.y, center.z, tick);
    }
}
