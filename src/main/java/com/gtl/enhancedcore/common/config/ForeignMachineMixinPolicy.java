package com.gtl.enhancedcore.common.config;

import java.util.Set;

/** Explicit feature groups; package-wide filters would also remove shared UI and safety fixes. */
public final class ForeignMachineMixinPolicy {
    private static final String PREFIX = "com.gtl.enhancedcore.mixin.";
    private static final Set<String> PERSONAL_WORLD_LIFECYCLE_MIXINS = Set.of(
            "mc.PersonalPlotFilePackMixin", "mc.PersonalPlotStorageMixin");
    private static final Set<String> STRUCTURE_MIXINS = Set.of(
            "gtceu.GtlMegastructurePatternMixin", "gtceu.LucidEtchdreamerPreviewMixin",
            "gtlcore.client.LucidSparsePreviewShapeMixin",
            "gtladditions.AntientropyBlueprintStructureMixin",
            "gtladditions.DoorOfCreatePassageMixin", "mc.GateTeleportAccessor",
            "gtladditions.MeridianClockMixin",
            "gtladditions.AstrographClockMixin", "gtladditions.client.AstrographNativeRendererMixin",
            "gtladditions.client.AntientropyBlueprintRenderMixin",
            "gtlcore.client.EyeOfHarmonyEffectAnchorMixin",
            "gtceu.client.DraconicCollapseLifecycleMixin", "gtceu.DraconicVolumeLifecycleMixin",
            "gtceu.client.UhvMachineBoundsMixin", "gtceu.client.UhvMachineRegistrationMixin",
            "gtceu.client.UhvMachineTesrMixin", "gtceu.FactoryPresentationControllerMixin",
            "gtceu.FactoryPresentationRecipeMixin", "gtladditions.Spq4ConcurrentPresentationMixin",
            "gtlcore.client.CelestialEffectViewDistanceMixin");
    private static final Set<String> ENHANCEMENT_MIXINS = Set.of(
            "gtlcore.PrimitiveVoidOreRecipeMixin", "gtlcore.PrimitiveVoidOreDimensionMixin",
            "gtlcore.PrimitiveVoidOreRecipeTypeMixin", "gtlcore.PrimitiveVoidOreStructureMixin",
            "gtlcore.PrimitiveVoidOreTooltipMixin",
            "gtlcore.HarmonyAddRecipesMixin",
            "jade.HarmonyAddParallelProviderMixin",
            "gtladditions.IvNativeForgeStateAccessor", "gtladditions.IvNativeForgeRecipeAccessor",
            "gtladditions.IvNativeAntientropyAccessor",
            "gtladditions.IvNativeTaixuAccessor", "gtladditions.IvNativeApocalypticAccessor",
            "gtladditions.SuperBufferWideInventoryMixin",
            "gtladditions.SuperBufferWideLimitInventoryMixin",
            "gtceu.IvNativeModifierMixin",
            "gtlcore.IvComputationRecipesMixin", "gtlcore.IvComputationScopeMixin",
            "gtlcore.IvNativeBatchMixin", "gtlcore.IvDissolvingTankMixin",
            "gtladditions.IvNativeBiologicalInputGuardMixin",
            "gtlcore.IvNativeRecipeThreadLimitMixin", "gtlcore.IvNativeGtlAddThreadLimitMixin",
            "gtceu.IvNativeMachineUiMixin", "gtceu.IvNativeTooltipMixin",
            "mc.PlantResearchRecipeMixin", "mc.MvCircuitAssemblerRecipeMixin", "gtceu.MvCircuitAssemblerTooltipMixin",
            "gtlcore.AutoConfigMaintenanceHatchMixin", "gtlcore.AutoConfigMaintenanceHatchAccessor",
            "gtlcore.BedrockDrillingRigNoBreakMixin", "gtlcore.AggregationDevicePatternBufferMixin",
            "gtlcore.SpaceProbeRecipeNoCWUMixin", "gtlcore.FissionReactorMachineMixin",
            "gtceu.FusionReactorParallelMixin", "gtceu.MachineDefinitionFusionParallelMixin",
            "gtceu.MachineDefinitionFissionTooltipMixin", "gtceu.MachineDefinitionFusionTooltipMixin",
            "gtceu.MachineDefinitionPatternBufferTooltipMixin", "gtceu.MachineDefinitionAssemblyLineParallelMixin",
            "gtceu.EngravingLaserComputationMixin",
            "gtceu.EngravingLaserRecipeLogicMixin", "gtceu.MachineDefinitionEngravingLaserTooltipMixin",
            "gtceu.MachineDefinitionDimensionalFocusEngravingArrayMixin",
            "gtceu.MachineDefinitionDimensionalFocusEngravingArrayTooltipMixin",
            "gtceu.MachineDefinitionStarUltimateForgeParallelMixin",
            "gtceu.MachineDefinitionStarUltimateForgeTooltipMixin",
            "gtceu.MultiblockMachineDefinitionStarUltimateForgeDisplayMixin",
            "gtceu.client.StellarForgeRendererMixin");

    private ForeignMachineMixinPolicy() {}

    public static boolean shouldApply(MachineOverrideConfig.Settings settings, String mixinClassName) {
        int boundary = ForeignStructureMixinBoundary.decision(settings, mixinClassName);
        if (boundary >= 0) return boundary != 0;
        String name = mixinClassName.startsWith(PREFIX) ? mixinClassName.substring(PREFIX.length()) : mixinClassName;
        if (PERSONAL_WORLD_LIFECYCLE_MIXINS.contains(name)) return true;
        if (name.equals("gtceu.GtlMegastructurePatternMixin") || name.equals("gtceu.AssemblyLinePatternBufferMixin"))
            return settings.replaceOriginalStructures() || settings.enhanceOriginalMachines();
        if (STRUCTURE_MIXINS.contains(name)) return settings.replaceOriginalStructures();
        if (ENHANCEMENT_MIXINS.contains(name)) return settings.enhanceOriginalMachines();
        // Includes buffer/CPU bridges used by our own IV machines, UI, performance and general fixes.
        return true;
    }
}
