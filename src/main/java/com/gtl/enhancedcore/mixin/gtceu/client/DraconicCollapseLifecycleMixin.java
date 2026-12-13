package com.gtl.enhancedcore.mixin.gtceu.client;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.client.renderer.DraconicCollapseEffects;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MultiblockControllerMachine.class, remap = false)
public abstract class DraconicCollapseLifecycleMixin {
    @Inject(method = "onLoad", at = @At("RETURN"))
    private void enhancedcore$trackDraconicCore(CallbackInfo ci) {
        if ((Object) this instanceof WorkableMultiblockMachine machine
                && machine.getLevel() instanceof ClientLevel level
                && DraconicCollapseEffects.ID.equals(machine.getDefinition().getId())) {
            DraconicCollapseEffects.track(level, machine);
        }
    }

    @Inject(method = "onUnload", at = @At("HEAD"))
    private void enhancedcore$untrackDraconicCore(CallbackInfo ci) {
        if ((Object) this instanceof WorkableMultiblockMachine machine
                && machine.getLevel() instanceof ClientLevel) {
            DraconicCollapseEffects.untrack(machine);
        }
    }
}
