package com.gtl.enhancedcore.mixin.tta;
import java.util.List;import com.gtl.enhancedcore.common.tta.Tta2Shapes;import com.gtl.enhancedcore.common.config.MachineOverrideConfig;import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=MultiblockMachineDefinition.class,remap=false,priority=1100)
public abstract class Tta2PageMixin {
 private boolean tta$fixed(){return Tta2Shapes.ID.equals(((MultiblockMachineDefinition)(Object)this).getId())&&MachineOverrideConfig.current().replaceOriginalStructures();}
 @Inject(method="getShapes",at=@At("HEAD"),cancellable=true)private void tta$oneSource(CallbackInfoReturnable<java.util.function.Supplier<List<MultiblockShapeInfo>>> ci){if(tta$fixed())ci.setReturnValue(Tta2Shapes::one);}
 @Inject(method={"isAllowExtendedFacing","isAllowFlip"},at=@At("HEAD"),cancellable=true)private void tta$fixedFacing(CallbackInfoReturnable<Boolean> ci){if(tta$fixed())ci.setReturnValue(false);}
 @Inject(method="getMatchingShapes",at=@At("HEAD"),cancellable=true)private void tta$one(CallbackInfoReturnable<List<MultiblockShapeInfo>> ci){if(Tta2Shapes.ID.equals(((MultiblockMachineDefinition)(Object)this).getId())&&MachineOverrideConfig.current().replaceOriginalStructures())ci.setReturnValue(Tta2Shapes.one());}
}