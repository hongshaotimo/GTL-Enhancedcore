package com.gtl.enhancedcore.mixin.ujf;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=OrbitalMachineShell.Spec.class,remap=false)
public abstract class Ujf2LegacySpecMixin{
 @Inject(method="appliesTo",at=@At("HEAD"),cancellable=true)private void ujf2$exclude(MultiblockControllerMachine m,CallbackInfoReturnable<Boolean> ci){if((Object)this==OrbitalMachineShell.Spec.FACTORY)ci.setReturnValue(false);}
}