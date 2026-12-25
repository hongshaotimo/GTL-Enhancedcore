package com.gtl.enhancedcore.mixin.cfr02;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
/** Only later source trees have generic FCT1: decline its legacy CFR1 contact, never another machine. */
@Pseudo @Mixin(targets="com.gtl.enhancedcore.common.structure.FittingShell",remap=false)
public abstract class Cfr02LegacyFitMixin{
 @Inject(method="create",at=@At("HEAD"),cancellable=true,require=0) private static void cfr02$ignore(MultiblockControllerMachine m,CallbackInfoReturnable<Object> ci){if(m!=null&&"gtl_enhancedcore:compressed_fusion_reactor_series".equals(m.getDefinition().getId().toString()))ci.setReturnValue(null);}
}