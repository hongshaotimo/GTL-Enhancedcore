package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.machine.dt3.Dt3Machine;
import com.gtl.enhancedcore.common.structure.Dt3Pattern;
import java.util.function.Function;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = MachineDefinition.class, remap = false)
public abstract class Dt3MachineSupplierMixin {
    @ModifyVariable(method = "setMachineSupplier", at = @At("HEAD"), argsOnly = true, require = 1)
    private Function<IMachineBlockEntity, MetaMachine> dt3$machine(Function<IMachineBlockEntity, MetaMachine> upstream) {
        return Dt3Pattern.enabled(((MachineDefinition) (Object) this).getId()) ? Dt3Machine::new : upstream;
    }
}
