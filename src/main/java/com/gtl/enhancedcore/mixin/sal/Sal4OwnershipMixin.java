package com.gtl.enhancedcore.mixin.sal;
import com.gtl.enhancedcore.common.structure.*;import com.gtl.enhancedcore.common.config.MachineOverrideConfig;import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(value=AddStructureOwnership.class,remap=false) public abstract class Sal4OwnershipMixin{
@Inject(method="owns",at=@At("HEAD"),cancellable=true)private static void sal$own(ResourceLocation id,CallbackInfoReturnable<Boolean> ci){
 if(id!=null&&"gtceu".equals(id.getNamespace())&&"suprachronal_assembly_line".equals(id.getPath())&&MachineOverrideConfig.current().replaceOriginalStructures()&&GtlMegastructurePatterns.targets(id))ci.setReturnValue(false);
}}