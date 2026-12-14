package com.gtl.enhancedcore.mixin.gtceu;

import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.common.machine.storage.CreativeTankMachine;
import com.gtl.enhancedcore.common.machine.storage.CreativeTankGrid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CreativeTankMachine.class, remap = false)
public abstract class CreativeTankGridMixin implements IActionHost {
    @Unique private CreativeTankGrid enhancedcore$creativeGrid;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void enhancedcore$attachCreativeGrid(IMachineBlockEntity holder, CallbackInfo ci) {
        enhancedcore$creativeGrid = new CreativeTankGrid((CreativeTankMachine) (Object) this);
    }

    @Override
    public IGridNode getActionableNode() {
        return enhancedcore$creativeGrid.getNode();
    }
}
