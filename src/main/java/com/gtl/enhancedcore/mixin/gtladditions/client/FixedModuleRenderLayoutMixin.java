package com.gtl.enhancedcore.mixin.gtladditions.client;

import com.gtladd.gtladditions.common.machine.multiblock.controller.ForgeOfTheAntichrist;
import com.gtladd.gtladditions.common.machine.multiblock.controller.LightHunterSpaceStation;
import com.gtladd.gtladditions.common.machine.multiblock.controller.MolecularAssemblerMultiblockMachine;
import com.gtladd.gtladditions.common.machine.multiblock.controller.SpaceElevatorMKII;
import com.gtladd.gtladditions.common.machine.multiblock.controller.bs.BiosphereIIIController;
import com.gtladd.gtladditions.common.machine.multiblock.controller.rrf.RecursiveReverseArray;
import java.util.List;
import org.gtlcore.gtlcore.utils.datastructure.ModuleRenderInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {LightHunterSpaceStation.class, RecursiveReverseArray.class, ForgeOfTheAntichrist.class,
        BiosphereIIIController.class, MolecularAssemblerMultiblockMachine.class, SpaceElevatorMKII.class}, remap = false)
public abstract class FixedModuleRenderLayoutMixin {
    // Each target gets its own field. These six layouts use only constant positions and definitions.
    @Unique private static volatile List<ModuleRenderInfo> enhancedcore$layout;

    @Inject(method = "getModulesForRendering()Ljava/util/List;", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$reuseLayout(CallbackInfoReturnable<List<ModuleRenderInfo>> cir) {
        var layout = enhancedcore$layout;
        if (layout != null) cir.setReturnValue(layout);
    }

    @Inject(method = "getModulesForRendering()Ljava/util/List;", at = @At("RETURN"), cancellable = true, require = 1)
    private void enhancedcore$rememberLayout(CallbackInfoReturnable<List<ModuleRenderInfo>> cir) {
        var layout = List.copyOf(cir.getReturnValue());
        enhancedcore$layout = layout;
        cir.setReturnValue(layout);
    }
}
