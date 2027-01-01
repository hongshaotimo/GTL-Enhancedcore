package com.gtl.enhancedcore;

import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.config.ForeignMachineMixinPolicy;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig.Settings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Set;

/** Exercises startup file lifecycle and independent Mixin selection for all option combinations. */
final class MachineOverrideConfigRegression {
    private static int assertions;

    static int run() throws Exception {
        assertions = 0;
        Path directory = Files.createTempDirectory("enhancedcore-machine-switches-");
        try {
            Path file = directory.resolve("config/startup.properties");
            check(MachineOverrideConfig.read(file).equals(new Settings(true, true)), "First start enables both switches");
            check(Files.readString(file).contains("完整重启"), "Generated file has UTF-8 instructions");
            for (boolean structures : new boolean[]{false, true}) {
                for (boolean enhancements : new boolean[]{false, true}) {
                    Files.writeString(file, "# user comment\nreplaceOriginalStructures=" + structures
                            + "\nenhanceOriginalMachines=" + enhancements + "\nextra=preserved\n");
                    var settings = MachineOverrideConfig.read(file);
                    check(settings.replaceOriginalStructures() == structures, "Structure setting follows the file");
                    check(settings.enhanceOriginalMachines() == enhancements, "Enhancement is independent of structures");
                    check(Files.readString(file).contains("extra=preserved"), "Reading preserves unknown keys");
                    String saved = Files.readString(file);
                    check(MachineOverrideConfig.read(file).equals(settings), "Restart keeps effective settings");
                    check(Files.readString(file).equals(saved), "Unchanged settings do not rewrite user files");
                    selection(settings);
                }
            }
            Files.writeString(file, "replaceOriginalStructures=false\n");
            check(MachineOverrideConfig.read(file).equals(new Settings(false, true)), "Missing second key defaults on independently");
            Files.writeString(file, "enhanceOriginalMachines=false\n");
            check(MachineOverrideConfig.read(file).equals(new Settings(true, false)), "Missing structure key defaults to on");
            Files.writeString(file, "replaceOriginalStructures=perhaps\n");
            try {
                MachineOverrideConfig.read(file);
                throw new AssertionError("Invalid values must not silently enable enhancements");
            } catch (IllegalArgumentException expected) { assertions++; }
            check(Files.readString(file).contains("perhaps"), "Invalid input stays available for correction");
        } finally {
            try (var files = Files.walk(directory)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        return assertions;
    }

    private static void selection(Settings settings) throws Exception {
        Set<String> structures = Set.of("gtceu.GtlMegastructurePatternMixin",
                "gtceu.LucidEtchdreamerPreviewMixin",
                "gtladditions.AntientropyBlueprintStructureMixin", "gtlcore.client.LucidSparsePreviewShapeMixin",
                "gtladditions.client.AntientropyBlueprintRenderMixin", "gtceu.client.DraconicCollapseLifecycleMixin",
                "gtladditions.DoorOfCreatePassageMixin", "mc.GateTeleportAccessor",
                "gtladditions.MeridianClockMixin", "gtladditions.AstrographClockMixin", "gtladditions.client.AstrographNativeRendererMixin",
                "gtlcore.client.EyeOfHarmonyEffectAnchorMixin",
                "gtlcore.client.CelestialEffectViewDistanceMixin");
        Set<String> shared = Set.of(
                // These hooks also serve our own machines with replacement disabled.
                "gtceu.DraconicVolumeLifecycleMixin", "gtceu.client.UhvMachineBoundsMixin",
                "gtceu.client.UhvMachineRegistrationMixin", "gtceu.client.UhvMachineTesrMixin",
                "worldedit.BlockStateTransitionsMixin", "alltheleaks.ChunkUnloadTrackingMixin",
                "AstralFlightMovementMixin", "gtceu.AssemblyManagerMachineLoadMixin",
                "gtlcore.AssemblyManagerBufferIndexMixin", "gtlcore.AeAccumulatorExactMixin",
                "gtlcore.AeWriteServiceExactMixin", "gtlcore.AeAsyncOutputBufferMixin",
                "gtlcore.AeAsyncOutputMergeMixin", "gtlcore.AeRefundFairnessMixin",
                "gtlcore.AeSyncOutputMergeMixin", "gtlcore.InfinityCellInventoryMixin",
                "gtlcore.FastInfinityCellInventoryMixin", "gtlcore.StorageManagerDiskAccessor",
                "gtlcore.StorageManagerLifecycleMixin", "gtlcore.NativeBatchOutputAccessor",
                "gtlcore.NativeBatchSettlementMixin", "gtladditions.SubspaceAssemblyRecipesMixin",
                "gtceu.ServerAmountSetWidgetMixin", "gtceu.WorldFragmentScriptRecipesMixin",
                "gtlcore.C2CommandToolsMixin", "gtlcore.C2CraftingDeltaMixin",
                "gtlcore.C2MachineDeltaMixin", "gtlcore.C2TimeAccelerationMixin",
                "gtlcore.FragmentMaterialsMixin", "gtlcore.MachineRecipeMaterialsMixin",
                "gtlcore.StructureMaterialsMixin", "gtlcore.SpaceElevatorTravelMixin",
                "gtceu.WorldFragmentLookupMixin", "mc.WorldFragmentRecipesMixin",
                "gtlcore.WorldFragmentCollectorMixin", "gtceu.MachineDefinitionWorldFragmentTooltipMixin",
                "gtceu.StructureSearchFormationInvoker", "gtlcore.PatternSlotMatchCacheMixin",
                "gtmadvancedhatch.GridEnergyHatchUlvMixin", "gtceu.GridEnergyHatchGeneratedRecipesMixin",
                "kjs.GridEnergyHatchScriptRecipesMixin", "kjs.AvaritiaKubeJSPluginNameMixin",
                "mc.GridEnergyHatchPackRecipesMixin", "gtceu.GridEnergyHatchPreviewMixin",
                "gtceu.GridEnergyHatchPatternMixin", "gtceu.GridEnergyHatchCandidatesMixin",
                "gtceu.SuprachronalRecipeModifierMixin", "gtladditions.SuprachronalDataCheckMixin",
                "gtladditions.ExoticChemicalIvTabMixin", "gtceu.IvNativeMutableAccessor",
                "gtlcore.IvNativeMultipleAccessor", "gtlcore.IvNativeAddMultipleAccessor",
                "gtlcore.ComputationClientUnloadMixin", "gtladditions.CloudOpticalDataCountMixin",
                "gtlcore.OverlimitCraftingServiceMixin", "gtlcore.PatternInputPaymentMixin",
                "gtlcore.MachineRecipeInputTypesMixin", "gtlcore.PatternCutBufferAccess",
                "gtlcore.AlloySourceFluidMixin", "gtceu.HangingSignRecipesMixin",
                "gtladditions.TerminalDismantleRemovedStructureAccessor", "gtladditions.TerminalDismantleStructureModifyAccessor",
                "mc.DraconicVolumeLevelMixin", "mc.DraconicBlockCollisionsMixin",
                "mc.DraconicCaptureMovementMixin", "mc.DraconicRadiumCollisionsMixin",
                "gtceu.FactoryBlockPatternStorageMixin", "gtladditions.CreateAggregationMixin",
                "gtladditions.GalaxyIndependentNativeLogicMixin", "gtladditions.GalaxyMatrixThreadsMixin",
                "gtceu.CreativeTankGridMixin", "gtlcore.WirelessCreativeTankTargetMixin",
                "client.AstralFlightCameraMixin", "client.AstralFlightCapeMixin",
                "client.AstralFlightPoseMixin", "client.AstralFlightRendererMixin",
                "gtladditions.client.StructureTierEmiCompatibilityMixin", "gtladditions.client.StructureUpgradePatternOutputMixin",
                "gtlcore.client.LazyPreviewJeiTransferMixin", "gtlcore.client.PatternBufferCutTooltipMixin",
                "gtladditions.client.AntichristBeamHotspotMixin", "gtladditions.client.AntichristBeamSegmentBufferMixin",
                "jeiguess.client.ItemNameIndexMixin", "gtlcore.client.SocketPreviewPartGateMixin",
                "gtlcore.client.FormedPreviewSceneMixin",
                // Repair indexing and preview geometry also run on native patterns.
                "gtlcore.PatternRetryBoundsMixin", "gtlcore.client.PreviewGeometryCacheMixin",
                "gtlcore.client.PreviewGeometryReloadMixin", "gtlcore.client.PreviewSliceInvoker",
                // FA-1 retains its persisted state when temporarily switched to native mode.
                // Replacement behavior itself is gated inside the hooks by ThroneHooks.enabled().
                "gtladditions.throne.ThroneHostMixin", "gtladditions.throne.ThroneModuleMixin",
                "gtladditions.throne.ThroneSaveMixin", "gtladditions.client.ThroneNativeRendererMixin",
                "gtceu.IdleRecipeSearchMixin", "gtladditions.AddSkyTearsRecipeCompatibilityMixin",
                "gtmadvancedhatch.AdvancedHatchLaserRecipeCompatibilityMixin",
                "gtceu.IvNativeRecipeLogicMixin", "gtceu.IvNativeParallelMixin", "gtceu.GalaxyRecipeLogicMixin", "gtceu.GalaxyMachineDisplayMixin", "gtceu.GalaxyConnectionHatchUiMixin", "gtladditions.GalaxyMutableModeMixin", "gtceu.RetiredLightHunterDefinitionMixin",
                // These hooks also serve our own machines; foreign targets are guarded inside the panel palette.
                "gtceu.StructurePanelAppearanceMixin", "gtceu.client.StructurePanelRendererMixin",
                "gtceu.client.GtRecipeGridMixin",
                "gtlcore.CreativeComputationSchedulerMixin", "gtlcore.CreativeComputationTransactionAccessor",
                "gtladditions.GalaxyThreadCapacityMixin", "gtladditions.GalaxyMachineCapacityMixin", "gtladditions.GalaxySpecialBudgetMixin", "gtladditions.GalaxyAddParallelMixin",
                "gtladditions.GalaxyWirelessEnergyHandlerMixin",
                "gtlcore.GalaxyParallelCapacityMixin", "gtlcore.GalaxyChanceSimulationMixin", "mc.PersonalPlotServerAccessor", "gtceu.PersonalPlotDimensionConditionMixin",
                "mc.PersonalPlotFilePackMixin", "mc.PersonalPlotStorageMixin",
                "gtlcore.client.BloomPendingPruneMixin",
                "gtlcore.client.BloomChunkProductionMixin", "gtlcore.ClientPatternSlotCapacityMixin",
                "gtceu.EmptyRecipeContentsMixin", "gtceu.StructureSearchControllerMixin",
                "gtceu.StructureSearchPatternMixin", "gtceu.StructureWorldIndexMixin", "gtceu.StructureSearchWakeMixin",
                "gtlcore.client.PreviewFootprintInfoMixin",
                "travelanchors.TravelAnchorRangeMixin",
                "gtceu.BlockPatternAccessor", "gtceu.MultiblockMachineDefinitionAccessor",
                "gtceu.RecipeModifierListAccessor", "gtceu.IMultiControllerLockFixMixin",
                "gtceu.MultiblockControllerLockFixMixin", "gtceu.MultiblockControllerMachinePartsFixMixin",
                "gtceu.WorkableActiveBlocksSnapshotMixin",
                "gtceu.MultiblockPartControllerPositionsAccessor",
                "gtceu.client.RemoteMachineUiHolderMixin",
                "gtceu.DisableNaturalOreGenerationMixin", "gtceu.LampMaterialStackMixin",
                "gtceu.MultiblockAutoRenameSuperBufferMixin", "gtceu.MachineDiagnosticDisplayMixin",
                "gtlcore.GTLItemsDebugPatternToolMixin", "gtlcore.TerminalLampCandidatesMixin",
                // Resource alias repair is independent of both foreign machine overrides.
                "client.RubberPlanksAliasMixin",
                // Compaction must not invalidate a live Forge annotation stream with either setting.
                "modernfix.ModFileScanDataCompactorMixin",
                "mc.LibXInteractionStackMixin",
                "gtlcore.StructureDetectNormalModeMixin",
                "gtlcore.WirelessTargetNetworksRequestMixin",
                "gtlcore.UltimateTerminalDismantleMixin",
                "gtlcore.TerminalDismantlePatternAccessor",
                "gtlcore.AdaptiveMaintenanceGravityConditionMixin",
                "gtladditions.BiosphereModulePowerMixin",
                "gtladditions.GridNetworkTerminalBigIntegerMixin",
                "gtmadvancedhatch.GridEnergyRecipeInputMixin", "gtceu.EnergyContainerListAccessor");
        var config = JsonParser.parseString(Files.readString(Path.of(
                "src/main/resources/gtl_enhancedcore.mixins.json"))).getAsJsonObject();
        // Core marks SourceTooltipRegister$AlloySmelter @OnlyIn(CLIENT), despite the common package.
        var alloy = new com.google.gson.JsonPrimitive("gtlcore.AlloySourceFluidMixin");
        check(config.getAsJsonArray("client").contains(alloy)
                        && !config.getAsJsonArray("mixins").contains(alloy)
                        && (!config.has("server") || !config.getAsJsonArray("server").contains(alloy)),
                "Alloy tooltip must only be registered on the physical client");
        var zoom = new com.google.gson.JsonPrimitive("performance.client.BiomeZoomResidueMixin");
        check(config.getAsJsonArray("client").contains(zoom)
                        && !config.getAsJsonArray("mixins").contains(zoom)
                        && (!config.has("server") || !config.getAsJsonArray("server").contains(zoom)),
                "Biome zoom optimization is confined to the physical client");
        // 7.8.24 (jar e6053e4b): independent shouldApply results for (structure, enhancement)
        // 00, 01, 10, 11, plus physical side and name. Pin the LF text even on CRLF checkouts.
        var lines = Files.readAllLines(Path.of("src/test/resources/machine-mixins-7.8.24.tsv"));
        var digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest((String.join("\n", lines) + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        check(java.util.HexFormat.of().formatHex(digest).equals(
                "732741f9c89d326a1e585a8c1d21152c49bc4543473fcb9c30aed94d774c3257"),
                "Unchanged release switch matrix");
        var masks = new java.util.HashMap<String, String>();
        for (String row : lines) {
            String[] fields = row.split("\t");
            check(fields.length == 3 && fields[0].matches("[01]{4}")
                            && masks.put(fields[1] + ":" + fields[2], fields[0]) == null,
                    "Unique release entry: " + row);
        }
        int column = (settings.replaceOriginalStructures() ? 2 : 0) + (settings.enhanceOriginalMachines() ? 1 : 0);
        Set<String> registered = new java.util.HashSet<>();
        for (String section : new String[]{"mixins", "client"}) {
            for (var entry : config.getAsJsonArray(section)) {
                String name = entry.getAsString();
                check(registered.add(name), "Duplicate Mixin across feature groups: " + name);
                boolean retained = shared.contains(name) || name.startsWith("ae2.") || name.startsWith("ae2ct.")
                        || name.startsWith("gtceu.RetiredMachine") || name.equals("mc.RetiredMachineRecipesMixin")
                        || name.startsWith("gtceu.Galaxy") || name.equals("gtladditions.GalaxyWirelessPowerBudgetMixin")
                        || name.startsWith("extendedae.client.") || name.startsWith("ftblibrary.client.")
                        || name.startsWith("ftbquests.client.")
                        || name.startsWith("jei.") || name.startsWith("jer.")
                        || name.startsWith("jade.") && !name.equals("jade.HarmonyAddParallelProviderMixin")
                        || name.startsWith("ldlib.") || name.startsWith("performance.") || name.startsWith("ftbchunks.")
                        || name.startsWith("mc.client.") || name.equals("mc.ChunkBlockEntityRemovalMixin") || name.equals("mc.SingularityConfigRecipesMixin")
                        || name.equals("gtceu.client.KeyBindDisconnectedSendMixin")
                        || name.equals("gtlcore.client.ForgeClientEventListenerJeiExtractMixin")
                        || name.equals("gtceu.client.MultiblockPreviewLayerConfigMixin")
                        || name.equals("gtlcore.client.PreviewSharedMemoryMixin")
                        || name.equals("gtlcore.client.PreviewPatternMemoryMixin")
                        || name.equals("gtlcore.client.PreviewCandidateSelectionMixin")
                        || name.equals("gtlcore.client.PreviewControlsBehaviorMixin")
                        || name.endsWith("PreviewAppearanceMixin")
                        || name.equals("gtlcore.client.PreviewCandidateAppearanceMixin")
                        || name.equals("gtlcore.client.PreviewTextControlAppearanceMixin")
                        || name.startsWith("gtlcore.IvBuffer") || name.startsWith("gtlcore.IvPatternBuffer")
                        || name.equals("gtlcore.IvSuperBufferMixin") || name.equals("gtlcore.IvCompatibleBufferUiMixin")
                        || name.equals("gtlcore.IvTransfiniteCraftingMixin") || name.equals("gtlcore.IvSmartDispatchMixin")
                        || name.equals("gtlcore.PatternBufferTerminalNameMixin")
                        || name.equals("gtlcore.SuperBufferNamePersistenceMixin");
                String mask = masks.remove(section + ":" + name);
                check(mask != null, "Unreviewed Mixin or physical side: " + section + ":" + name);
                if (name.equals("gtceu.GtlMegastructurePatternMixin") || name.equals("gtceu.AssemblyLinePatternBufferMixin"))
                    check(mask.equals("0111"), "Both switches independently require " + name);
                else if (structures.contains(name)) check(mask.equals("0011"), "Structure hook: " + name);
                else if (retained) check(mask.equals("1111"), "Shared hook: " + name);
                boolean expected = mask.charAt(column) == '1';
                check(ForeignMachineMixinPolicy.shouldApply(settings, "com.gtl.enhancedcore.mixin." + name) == expected,
                        "Mixin feature boundary: " + name + " / " + settings);
            }
        }
        check(masks.isEmpty(), "Missing released Mixins: " + masks.keySet());
        for (String name : structures) {
            check(registered.contains(name), "Missing structure Mixin: " + name);
        }
        for (String name : shared) {
            check(registered.contains(name), "Missing shared Mixin: " + name);
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        assertions++;
    }
}
