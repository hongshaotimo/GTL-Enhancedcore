package com.gtl.enhancedcore.mixin.gtladditions.client;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.CelestialEffectAnchors;
import com.gtladd.gtladditions.client.render.machine.ArcanicAstrographRender;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keep ADD's current orbit renderer centred on the restored chamber. */
@Mixin(value = ArcanicAstrographRender.class, remap = false)
public abstract class ArcanicAstrographEffectAnchorMixin {
    @ModifyExpressionValue(method = {"render", "shouldRender"}, at = @At(value = "INVOKE", target =
            "Lcom/gtladd/gtladditions/client/render/machine/ArcanicAstrographRender;center(Lnet/minecraft/core/Direction;)Lnet/minecraft/world/phys/Vec3;"), require = 2)
    private Vec3 enhancedcore$blueprintCenter(Vec3 original, BlockEntity blockEntity) {
        return CelestialEffectAnchors.astrograph((MultiblockControllerMachine) ((IMachineBlockEntity) blockEntity).getMetaMachine());
    }
}
