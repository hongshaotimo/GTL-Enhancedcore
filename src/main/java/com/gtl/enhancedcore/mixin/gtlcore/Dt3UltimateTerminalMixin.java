package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.integration.terminal.Dt3Terminal;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = UltimateTerminalBehavior.class, priority = 1400, remap = false)
public abstract class Dt3UltimateTerminalMixin {
    @Shadow private UltimateTerminalBehavior.AutoBuildSetting getAutoBuildSetting(ItemStack stack) {
        throw new AssertionError();
    }

    @Inject(method = "useOn", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$dt3(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (Dt3Terminal.use(context, this::getAutoBuildSetting)) cir.setReturnValue(InteractionResult.CONSUME);
    }
}
