package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.gtlcore.gtlcore.utils.datastructure.ModuleRenderInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/** Client only. ModuleRenderInfo is stripped on dedicated servers. */
@Mixin(targets = "com.gtladd.gtladditions.common.machine.multiblock.controller.SpaceElevatorMKII", remap = false)
public abstract class Elevator22ModulePreviewMixin {
    @Inject(method = "getModulesForRendering", at = @At("RETURN"), cancellable = true, require = 1)
    private void enhanced$correctFourPreviewFaces(CallbackInfoReturnable<List<ModuleRenderInfo>> cir) {
        var host = (WorkableMultiblockMachine) (Object) this;
        if (!StructurePatterns.usesReplacement(host.getDefinition())) return;
        var old = cir.getReturnValue();
        if (old == null || old.size() != 56) return;

        int[] x = {21, 21, -21, -21};
        int[] z = {4, 2, 4, 2};
        for (int k = 0; k < 4; k++) {
            var m = old.get(20 + k);
            if (!m.worldOffset().equals(new BlockPos(x[k], 0, z[k]))
                    || m.hostFront() != Direction.NORTH || m.hostUp() != Direction.UP
                    || m.moduleFront() != (k < 2 ? Direction.WEST : Direction.EAST)
                    || m.moduleUp() != Direction.UP) return;
        }
        var corrected = new ArrayList<>(old);
        for (int k = 0; k < 4; k++) {
            var m = old.get(20 + k);
            corrected.set(20 + k, new ModuleRenderInfo(m.worldOffset(), m.hostFront(), m.hostUp(),
                    k % 2 == 0 ? Direction.NORTH : Direction.SOUTH, m.moduleUp(), m.moduleDefinition(), m.flipped()));
        }
        cir.setReturnValue(List.copyOf(corrected));
    }
}
