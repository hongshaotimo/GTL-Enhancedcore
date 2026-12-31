package com.gtl.enhancedcore.mixin.acv;

import com.gtl.enhancedcore.common.acv.Acv1Coils;
import com.gtladd.gtladditions.api.machine.multiblock.GTLAddCoilWorkableElectricMultipleRecipesMultiblockMachine;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** ADD prints the native parallel value here but omits its temperature input. */
@Pseudo
@Mixin(targets = "com.gtladd.gtladditions.api.machine.multiblock.GTLAddWorkableElectricMultipleRecipesMachine", remap = false)
public abstract class Acv1TemperatureMixin {
    @Inject(method = "addParallelDisplay", at = @At("HEAD"), require = 1)
    private void enhancedcore$coilTemperature(List<Component> lines, CallbackInfo ci) {
        if ((Object) this instanceof GTLAddCoilWorkableElectricMultipleRecipesMultiblockMachine machine
                && machine.isFormed() && Acv1Coils.ID.equals(machine.getDefinition().getId())) {
            lines.add(Component.translatable("gtl_enhancedcore.parallel.coil_temperature",
                    Component.literal(Integer.toString(machine.getCoilType().getCoilTemperature()))
                            .withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.GRAY));
        }
    }
}
