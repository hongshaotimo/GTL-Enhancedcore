package com.gtl.enhancedcore.mixin.tta;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
@Mixin(targets="com.gtladd.gtladditions.common.machine.multiblock.controller.TaixuTurbidArray",remap=false)
public abstract class Tta2GaugeMixin {
 @ModifyConstant(method="addDisplayText",constant=@Constant(stringValue="gtceu.machine.taixu.gui.tooltip.0"),require=1)
 private String tta$fixed(String key){return MachineOverrideConfig.current().replaceOriginalStructures()?"gtl_enhancedcore.tta2.fixed":key;}
}