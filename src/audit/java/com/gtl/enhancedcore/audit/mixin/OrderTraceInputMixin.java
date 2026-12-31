package com.gtl.enhancedcore.audit.mixin;

import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Isolated shortcut fixture only. No system input and no production or shared audit registration. */
@Mixin(Screen.class)
abstract class OrderTraceInputMixin {
    @Inject(method = "m_96638_()Z", at = @At("HEAD"), cancellable = true, remap = false)
    private static void trace$simulateShift(CallbackInfoReturnable<Boolean> result) {
        if (Boolean.getBoolean("gtl.trace.test.simulateShift")) result.setReturnValue(true);
    }
}
