package com.gtl.enhancedcore.mixin.cal;
import java.util.function.Supplier;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.Cal1Pattern;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockMachineDefinitionAccessor;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
/** Wrap the complete setter, including the existing 3-aisle buffer enhancement and any cancellation.
 * The old coordinates are read from the original predicate grid, never applied to the new pattern. */
@Mixin(value=MultiblockMachineDefinition.class,remap=false)
public abstract class Cal1PatternMixin {
 @WrapMethod(method="setPatternFactory")
 private void cal$remap(Supplier<BlockPattern> factory,Operation<Void> original){
  original.call(factory);var definition=(MultiblockMachineDefinition)(Object)this;
  if(!Cal1Pattern.ID.equals(definition.getId())||!MachineOverrideConfig.current().replaceOriginalStructures())return;
  ((MultiblockMachineDefinitionAccessor)this).gtlEnhancedcore$setPatternFactory(Cal1Pattern.select(definition.getPatternFactory()));
 }
}