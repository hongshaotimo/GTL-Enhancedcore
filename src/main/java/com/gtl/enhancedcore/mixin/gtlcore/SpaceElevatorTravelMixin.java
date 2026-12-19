package com.gtl.enhancedcore.mixin.gtlcore;

import com.lowdragmc.lowdraglib.gui.util.ClickData;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The industrial elevator keeps all processing, connection and configurator controls. */
@Mixin(targets = "org.gtlcore.gtlcore.common.machine.multiblock.electric.SpaceElevatorMachine", remap = false)
public abstract class SpaceElevatorTravelMixin {
    @Inject(method = "addDisplayText", at = @At(value = "CONSTANT", args = "stringValue=gtceu.machine.space_elevator.set_out"),
            cancellable = true, require = 1)
    private void enhancedcore$hideTravel(List<Component> text, CallbackInfo ci) { ci.cancel(); }

    @Inject(method = "handleDisplayClick", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$disableTravel(String action, ClickData click, CallbackInfo ci) {
        if ("set_out".equals(action)) ci.cancel();
    }
}
