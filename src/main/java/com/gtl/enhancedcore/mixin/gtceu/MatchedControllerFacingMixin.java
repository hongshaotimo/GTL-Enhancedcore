package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.FormedFacing;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MultiblockControllerMachine.class, remap = false)
public abstract class MatchedControllerFacingMixin implements FormedFacing {
    @Unique private volatile Direction enhancedcore$front;

    @Override public Direction enhancedcore$matchedFront() { return enhancedcore$front; }
    @Override public void enhancedcore$setMatchedFront(Direction front) { enhancedcore$front = front; }

    @Inject(method = "onStructureFormed", at = @At("HEAD"), require = 1)
    private void enhancedcore$commitFront(CallbackInfo ci) {
        var machine = (MultiblockControllerMachine) (Object) this;
        if (!machine.isRemote() && !machine.hasFrontFacing()) {
            enhancedcore$front = machine.getMultiblockState().getMatchContext().get(FormedFacing.KEY);
        }
    }
}
