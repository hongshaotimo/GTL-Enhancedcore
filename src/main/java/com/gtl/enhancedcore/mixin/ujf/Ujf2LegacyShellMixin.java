package com.gtl.enhancedcore.mixin.ujf;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell;
import com.gtl.enhancedcore.common.ujf.Ujf2Site;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
/** The UJF-2 registered controller has its own exact renderer and collision. Other orbital shells are untouched. */
@Mixin(value=OrbitalMachineShell.class,remap=false)
public abstract class Ujf2LegacyShellMixin{
 @Inject(method="spec",at=@At("HEAD"),cancellable=true)private static void ujf2$exclude(MultiblockControllerMachine m,CallbackInfoReturnable<OrbitalMachineShell.Spec> ci){if(Ujf2Site.ID.equals(m.getDefinition().getId()))ci.setReturnValue(null);}
}