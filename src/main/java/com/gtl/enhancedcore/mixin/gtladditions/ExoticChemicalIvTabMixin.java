package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.gui.fancy.TabsWidget;
import com.gtl.enhancedcore.common.recipe.iv.IvExoticChemical;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ExoticChemicalComplex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ExoticChemicalComplex.class, remap = false)
public abstract class ExoticChemicalIvTabMixin {
    // Structure changes must publish the mode even when every chemical unit is paused.
    @Inject(method = {"publishStructure", "onStructureInvalid", "onPartUnload"}, at = @At("TAIL"), require = 3)
    private void enhanced$syncOrderMode(CallbackInfo ci) {
        var host = (ExoticChemicalComplex)(Object)this;
        if (!host.isRemote()) IvMachineScope.crossRecipeEnabled(host);
    }

    @Inject(method = "attachSideTabs", at = @At("TAIL"), require = 1)
    private void enhanced$ordersTab(TabsWidget tabs, CallbackInfo ci) {
        IvExoticChemical.attachOrdersTab((ExoticChemicalComplex)(Object)this, tabs);
    }
}
