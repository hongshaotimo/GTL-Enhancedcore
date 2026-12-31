package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.machine.hatch.ThreadHatchMachine;
import com.gtl.enhancedcore.common.machine.hatch.ThreadHatches;
import java.util.function.IntSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MultiblockControllerMachine.class, remap = false)
public abstract class ThreadHatchControllerMixin implements ThreadHatches.Controller {
    @Unique private IntSupplier enhancedcore$threadPart;

    @Override public IntSupplier enhancedcore$threadHatch() { return enhancedcore$threadPart; }

    @Inject(method = {"onStructureFormed", "onPartsUpdated"}, at = @At("RETURN"), require = 2)
    private void enhancedcore$indexThreads(CallbackInfo ci) {
        enhancedcore$threadPart = null;
        var controller = (MultiblockControllerMachine) (Object) this;
        for (var part : controller.getParts()) {
            if (part instanceof IntSupplier supplier
                    && ThreadHatchMachine.THREAD_HATCH.isApplicable(part.self().getDefinition().getBlock())) {
                enhancedcore$threadPart = supplier;
                break;
            }
        }
    }

    @Inject(method = {"onStructureInvalid", "onPartUnload", "onUnload"}, at = @At("HEAD"), require = 3)
    private void enhancedcore$clearThreads(CallbackInfo ci) {
        enhancedcore$threadPart = null;
    }
}
