package com.gtl.enhancedcore.mixin.jade;

import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import snownee.jade.api.BlockAccessor;

/** Keep Jade's original machine-mode renderer, replacing only the active IV mode data. */
@Mixin(targets = "com.gregtechceu.gtceu.integration.jade.provider.MachineModeProvider",
        priority = 900, remap = false)
public abstract class IvMachineModeProviderMixin {
    @Inject(method = "appendServerData(Lnet/minecraft/nbt/CompoundTag;Lsnownee/jade/api/BlockAccessor;)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void gtle$crossRecipeMode(CompoundTag data, BlockAccessor accessor, CallbackInfo ci) {
        if (!(accessor.getBlockEntity() instanceof MetaMachineBlockEntity entity)
                || !(entity.getMetaMachine() instanceof WorkableElectricMultiblockMachine machine)) return;
        // The forge has three simultaneous rows, never a selected recipe map.
        if (machine instanceof com.gtl.enhancedcore.common.machine.dt3.Dt3Machine) {
            data.remove("RecipeTypes");
            data.remove("CurrentRecipeType");
            ci.cancel();
            return;
        }
        if (!IvMachineScope.crossRecipeEnabled(machine)) return;

        // GTCEu's appendTooltip translates each ResourceLocation as namespace.path.
        // A single synthetic entry lets its compact and expanded views use the same mode.
        ListTag modes = new ListTag();
        modes.add(StringTag.valueOf(com.gtl.enhancedcore.common.recipe.iv.IvMachineDisplay.MODE_ID));
        data.put("RecipeTypes", modes);
        data.putInt("CurrentRecipeType", 0);
        ci.cancel();
    }
}
