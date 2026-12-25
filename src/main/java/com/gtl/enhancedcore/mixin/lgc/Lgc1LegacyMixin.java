package com.gtl.enhancedcore.mixin.lgc;
import com.gtl.enhancedcore.common.lgc.Lgc1Site;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(value=DraconicVolumes.class,remap=false)
public abstract class Lgc1LegacyMixin {
 @Inject(method="isFactoryAttachment",at=@At("HEAD"),cancellable=true,require=1)
 private static void lgc$obsolete(MultiblockControllerMachine m,CallbackInfoReturnable<Boolean> c){
  if(Lgc1Site.ID.equals(m.getDefinition().getId())&&Lgc1Site.enabled())c.setReturnValue(false);
 }
}
