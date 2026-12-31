package com.gtl.enhancedcore.mixin.gtceu;

import com.google.common.base.Suppliers;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gtl.enhancedcore.common.structure.AddStructureOwnership;
import com.gtl.enhancedcore.common.structure.AssemblyLineK1;
import com.gtl.enhancedcore.common.structure.CreateAggregation;
import com.gtl.enhancedcore.common.structure.Dt3Pattern;
import com.gtl.enhancedcore.common.structure.EicV1Structure;
import com.gtl.enhancedcore.common.structure.DesulfurizerDs01;
import com.gtl.enhancedcore.common.structure.LargeCrackerLr01;
import com.gtl.enhancedcore.common.structure.NeutronActivatorY1;
import com.gtl.enhancedcore.common.structure.GtlMegastructurePatterns;
import com.gtl.enhancedcore.common.structure.FourthBatchPatterns;
import com.gtl.enhancedcore.common.structure.SpaceElevatorMaintenance;
import com.gtl.enhancedcore.common.structure.NativeIsolationPatterns;
import com.gtl.enhancedcore.common.structure.NativeStructureHollowing;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import java.util.List;
import java.util.function.Supplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = MultiblockMachineDefinition.class, remap = false)
public abstract class GtlMegastructurePatternMixin {
    @ModifyVariable(method = "setPatternFactory", at = @At("HEAD"), argsOnly = true)
    private Supplier<BlockPattern> enhanced$replaceGeometry(Supplier<BlockPattern> original) {
        var definition = (MultiblockMachineDefinition) (Object) this;
        // AssemblyLinePatternBufferMixin owns the ordering of the native ability copy
        // and the repeatable replacement; don't hollow or rewrite that input first.
        if (AssemblyLineK1.ID.equals(definition.getId())) return original;
        boolean enhance = MachineOverrideConfig.current().enhanceOriginalMachines();
        boolean replace = MachineOverrideConfig.current().replaceOriginalStructures();
        if (Dt3Pattern.enabled(definition.getId())) return Dt3Pattern.select(original);
        if (replace && CreateAggregation.ID.equals(definition.getId()))
            return StructurePatterns.markReplacement(definition.getId(), Suppliers.memoize(CreateAggregation::pattern));
        if (replace && SpaceElevatorMaintenance.matches(definition.getId()) && GtlMegastructurePatterns.targets(definition.getId()))
            return StructurePatterns.markReplacement(definition.getId(), SpaceElevatorMaintenance.replacementFactory(definition.getId(), original, enhance));
        if (enhance && SpaceElevatorMaintenance.matches(definition.getId()))
            return Suppliers.memoize(() -> {
                var pattern = SpaceElevatorMaintenance.forbidden(original.get());
                return replace ? NativeStructureHollowing.optimize(definition.getId(), pattern) : pattern;
            });
        if (enhance && (NativeIsolationPatterns.targets(definition.getId())
                || !replace && com.gtl.enhancedcore.common.recipe.iv.IvMachineScope.nativeTarget(definition.getId())))
            return Suppliers.memoize(() -> {
                var pattern = NativeIsolationPatterns.restrict(definition.getId(), original.get());
                return replace ? NativeStructureHollowing.optimize(definition.getId(), pattern) : pattern;
            });
        if (!replace || AddStructureOwnership.owns(definition.getId())) return original;
        if (DesulfurizerDs01.ID.equals(definition.getId())) return DesulfurizerDs01.select(original);
        if (LargeCrackerLr01.ID.equals(definition.getId())) return LargeCrackerLr01.select(original);
        if (NeutronActivatorY1.ID.equals(definition.getId())) return NeutronActivatorY1.select(original);
        if (EicV1Structure.target(definition.getId())) return EicV1Structure.select(original);
        if (GtlMegastructurePatterns.targets(definition.getId()))
            return StructurePatterns.markReplacement(definition.getId(),
                    GtlMegastructurePatterns.wrapFactory(definition.getId(), original));
        return Suppliers.memoize(() -> NativeStructureHollowing.optimize(definition.getId(), original.get()));
    }

    @ModifyVariable(method = "setShapes", at = @At("HEAD"), argsOnly = true)
    private Supplier<List<MultiblockShapeInfo>> enhanced$useMatchingPreview(Supplier<List<MultiblockShapeInfo>> original) {
        var definition = (MultiblockMachineDefinition) (Object) this;
        boolean replace = MachineOverrideConfig.current().replaceOriginalStructures();
        boolean enhance = MachineOverrideConfig.current().enhanceOriginalMachines();
        var id = definition.getId();
        boolean baseElevator = enhance && id.getNamespace().equals("gtceu") && SpaceElevatorMaintenance.matches(id);
        if (replace && FourthBatchPatterns.MBF.equals(id)) return () ->
                StructurePatterns.usesReplacement(definition)
                        ? FourthBatchPatterns.megaBlastPreviews(definition.getPatternFactory().get())
                        : original.get();
        if (replace && (DesulfurizerDs01.ID.equals(id) || LargeCrackerLr01.ID.equals(id)
                || NeutronActivatorY1.ID.equals(id) || EicV1Structure.target(id))) return () -> {
            var pattern = definition.getPatternFactory().get();
            if (!StructurePatterns.usesReplacement(definition)) return original.get();
            if (NeutronActivatorY1.ID.equals(id)) return List.of(
                    new MultiblockShapeInfo(pattern.getPreview(new int[]{1, 1, 1, 8, 1, 1, 1})));
            return List.of(new MultiblockShapeInfo(pattern.getPreview(
                    NativeStructureHollowing.minimumRepetitions(pattern.aisleRepetitions))));
        };
        if (!(replace && (CreateAggregation.ID.equals(id) || Dt3Pattern.ID.equals(id) || GtlMegastructurePatterns.targets(id)) || baseElevator)) return original;
        // Keep native ADD preview suppliers and tier variants, including the MKII elevator.
        // The base elevator still rebuilds its page to reflect the maintenance-port restriction.
        // Keep only the recipe for rebuilding the preview. GTLCore already bounds its client shape cache.
        return () -> {
            var pattern = definition.getPatternFactory().get();
            int[] repetitions = NativeStructureHollowing.minimumRepetitions(pattern.aisleRepetitions);
            return List.of(new MultiblockShapeInfo(pattern.getPreview(repetitions)));
        };
    }
}
