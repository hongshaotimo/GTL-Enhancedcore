package com.gtl.enhancedcore.mixin.tta;
import com.gregtechceu.gtceu.api.data.RotationState;import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;
@Mixin(targets="com.gtladd.gtladditions.common.machine.multiblock.MultiBlockMachine",remap=false)
public abstract class Tta2RegistrationMixin {
 @ModifyArg(method="<clinit>",slice=@Slice(from=@At(value="CONSTANT",args="stringValue=taixu_turbid_array"),to=@At(value="FIELD",target="Lcom/gtladd/gtladditions/common/machine/multiblock/MultiBlockMachine;TAIXU_TURBID_ARRAY:Lcom/gregtechceu/gtceu/api/machine/MultiblockMachineDefinition;")),at=@At(value="INVOKE",target="Lcom/gregtechceu/gtceu/api/registry/registrate/MultiblockMachineBuilder;rotationState(Lcom/gregtechceu/gtceu/api/data/RotationState;)Lcom/gregtechceu/gtceu/api/registry/registrate/MultiblockMachineBuilder;"),index=0,require=1,allow=1)
 private static RotationState tta$horizontal(RotationState state){
  if(state!=RotationState.Y_AXIS)throw new IllegalStateException("Unexpected TTA registration orientation");return MachineOverrideConfig.current().replaceOriginalStructures()?RotationState.NON_Y_AXIS:state;
 }
 @ModifyConstant(method="<clinit>",constant=@Constant(stringValue="gtceu.machine.taixuturbidarray.tooltip.0"),require=1,allow=1) private static String tta$hint0(String original){return MachineOverrideConfig.current().replaceOriginalStructures()?"gtl_enhancedcore.tta2.0":original;}
 @ModifyConstant(method="<clinit>",constant=@Constant(stringValue="gtceu.machine.taixuturbidarray.tooltip.2"),require=1,allow=1) private static String tta$hint2(String original){return MachineOverrideConfig.current().replaceOriginalStructures()?"gtl_enhancedcore.tta2.2":original;}
 @ModifyConstant(method="<clinit>",constant=@Constant(stringValue="gtceu.machine.taixuturbidarray.tooltip.3"),require=1,allow=1) private static String tta$hint3(String original){return MachineOverrideConfig.current().replaceOriginalStructures()?"gtl_enhancedcore.tta2.3":original;}
 @ModifyConstant(method="<clinit>",constant=@Constant(stringValue="gtceu.machine.taixuturbidarray.tooltip.4"),require=1,allow=1) private static String tta$hint4(String original){return MachineOverrideConfig.current().replaceOriginalStructures()?"gtl_enhancedcore.tta2.4":original;}
 @ModifyConstant(method="<clinit>",constant=@Constant(stringValue="gtceu.machine.taixuturbidarray.tooltip.5"),require=1,allow=1) private static String tta$hint5(String original){return MachineOverrideConfig.current().replaceOriginalStructures()?"gtl_enhancedcore.tta2.5":original;}
}