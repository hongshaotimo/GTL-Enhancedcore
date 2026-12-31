package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.integration.terminal.Dt3Terminal;
import com.hepdd.gtmthings.common.item.AdvancedTerminalBehavior;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = AdvancedTerminalBehavior.class, remap = false)
public abstract class Dt3AdvancedTerminalMixin {
    @Inject(method = "useOn", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$dt3(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (Dt3Terminal.use(context, null)) cir.setReturnValue(InteractionResult.CONSUME);
    }
}
