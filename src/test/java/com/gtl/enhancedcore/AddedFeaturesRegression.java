package com.gtl.enhancedcore;

import com.gtl.enhancedcore.common.config.PreviewLayerSettings;
import java.nio.file.Files;
import java.nio.file.Path;

/** Contracts for the requested ADD threads, client preview option and MAX maintenance part. */
final class AddedFeaturesRegression {
    static int run() throws Exception {
        int checks = 0;
        check(PreviewLayerSettings.parse("# comment\npreviewLayers=true\n"), "True setting is parsed"); checks++;
        check(!PreviewLayerSettings.parse("previewLayers=false\n"), "False setting is parsed"); checks++;
        try {
            PreviewLayerSettings.parse("previewLayers=maybe\n");
            throw new AssertionError("Invalid preview layer setting must be rejected");
        } catch (IllegalArgumentException expected) { checks++; }

        String addRegistration = Files.readString(Path.of(
                "src/main/java/com/gtl/enhancedcore/common/registration/AddMutableMachineRegistration.java"));
        String mutable = Files.readString(Path.of(
                "src/main/java/com/gtl/enhancedcore/common/machine/WoodDistillationMutableMachine.java"));
        check(addRegistration.contains("MultiBlockMachineB.WOOD_DISTILLATION")
                        && addRegistration.contains("applyWoodDistillation()"),
                "Wood distillation is swapped to the ADD mutable machine supplier"); checks++;
        check(mutable.contains("CROSS_RECIPE_THREADS = 15") && mutable.contains("threadBaseline()"),
                "Wood distillation uses 15 ADD cross-recipe threads as its base"); checks++;
        check(mutable.contains("onStructureFormed()") && mutable.contains("setUseMultipleRecipes(true)"),
                "Wood distillation enables ADD multiple-recipe mode after formation"); checks++;
        String tooltipMixin = Files.readString(Path.of(
                "src/main/java/com/gtl/enhancedcore/mixin/gtceu/IvNativeTooltipMixin.java"));
        check(tooltipMixin.contains("id.getPath().equals(\"wood_distillation\")")
                        && tooltipMixin.contains("\"wood_distillation\""),
                "Wood distillation has an explicit ADD tooltip route"); checks++;
        check(com.gtl.enhancedcore.common.util.TooltipPolicy.page("wood_distillation").summary()
                        .contains("tooltip.gtl_enhancedcore.wood_distillation.threads"),
                "Wood distillation tips declare the 15-thread ADD capability"); checks++;
        check(!Files.readString(Path.of("src/main/java/com/gtl/enhancedcore/common/recipe/iv/IvMachineScope.java"))
                        .contains("wood_distillation"), "Wood distillation stays outside IV isolation"); checks++;

        String previewMixin = Files.readString(Path.of(
                "src/main/java/com/gtl/enhancedcore/mixin/gtceu/client/MultiblockPreviewLayerConfigMixin.java"));
        check(previewMixin.contains("!PreviewLayerConfig.enabled()") && previewMixin.contains("LAST_LAYER = -1"),
                "Disabled local option resets GTLCore's layer selector"); checks++;
        String resonator = Files.readString(Path.of(
                "src/main/java/com/gtl/enhancedcore/common/machine/EndCrystalResonatorMachine.java"));
        check(resonator.contains("GENERATION_MULTIPLIER = 2L")
                        && resonator.contains("amperageForTier(tier) * GENERATION_MULTIPLIER"),
                "Every end-crystal resonator generates twice its previous EU/t"); checks++;

        var common = Path.of("src/main/java/com/gtl/enhancedcore/common");
        var wireless = Files.readString(common.resolve("registration/WirelessMachineRegistration.java"));
        check(wireless.split("toLowerCase\\(Locale\\.ROOT\\)", -1).length == 3,
                "Tier-generated wireless IDs must not depend on the JVM default locale"); checks++;
        var charger = Files.readString(common.resolve("machine/WirelessChargerMachine.java"));
        for (String machine : java.util.List.of(resonator, charger)) {
            check(machine.contains("player instanceof ServerPlayer") && !machine.contains(".players()"),
                    "An unowned wireless machine cannot use a nearby player's account"); checks++;
        }
        check(resonator.indexOf("subscribeServerTick(") > resonator.indexOf("void onLoad()")
                        && resonator.contains("energySubscription.unsubscribe()"),
                "A reloaded resonator must restore its tick subscription"); checks++;
        check(resonator.replace("\r", "").contains("@Persisted\n    private int wirelessFlushTicks;")
                        && charger.replace("\r", "").contains("@Persisted\n    private int scanTimer;"),
                "The settlement phase must survive the same save as the pending EU"); checks++;
        var diagnostics = Files.readString(common.resolve("recipe/MachineDiagnostics.java"));
        int multiblockGuard = diagnostics.indexOf("if (!(machine instanceof WorkableMultiblockMachine");
        for (String type : java.util.List.of("EndCrystalResonatorMachine", "WirelessChargerMachine")) {
            int branch = diagnostics.indexOf("machine instanceof " + type);
            check(branch >= 0 && branch < multiblockGuard,
                    "Single-block wireless diagnostics must run before the multiblock guard: " + type); checks++;
        }

        var terminal = Files.readString(common.resolve("machine/CausalityTerminalMachine.java"));
        String run = terminal.substring(terminal.indexOf("private void runTick()"), terminal.indexOf("private void cancelRun()"));
        int finished = run.indexOf("progress >= runTicks()");
        int powerCheck = run.indexOf("energyContainer.getEnergyStored()");
        check(finished >= 0 && finished < powerCheck && run.substring(finished, powerCheck).contains("tryFinish();"),
                "CT-1 must retry paid output before checking or debiting power"); checks++;
        check(run.contains("long paid = this.energyContainer.removeEnergy(eut);")
                        && run.contains("if (paid != eut)")
                        && run.indexOf("if (paid != eut)") < run.indexOf("this.progress++;")
                        && run.contains("if (paid > 0) this.energyContainer.addEnergy(paid);"),
                "CT-1 must honor the actual positive debit and refund only a partial transfer"); checks++;

        String maintenance = Files.readString(Path.of(
                "src/main/java/com/gtl/enhancedcore/common/machine/hatch/AdaptiveMaintenanceHatchMachine.java"));
        check(maintenance.contains("CleanroomType.CLEANROOM")
                        && maintenance.contains("CleanroomType.STERILE_CLEANROOM")
                        && maintenance.contains("GTLCleanroomType.LAW_CLEANROOM") && maintenance.contains("return true;"),
                "Adaptive MAX hatch provides clean, sterile and law cleanroom environments"); checks++;
        check(maintenance.contains("implements ICleanroomProvider, IGravityPartMachine")
                        && maintenance.contains("public int getCurrentGravity()"),
                "Adaptive MAX hatch exposes GTLCore gravity-part capability"); checks++;
        String gravityMixin = Files.readString(Path.of(
                "src/main/java/com/gtl/enhancedcore/mixin/gtlcore/AdaptiveMaintenanceGravityConditionMixin.java"));
        check(gravityMixin.contains("GravityCondition.class")
                        && gravityMixin.contains("AdaptiveMaintenanceHatchMachine.class::isInstance")
                        && gravityMixin.contains("cir.setReturnValue(true)"),
                "Adaptive MAX hatch satisfies both discrete GTLCore gravity conditions"); checks++;
        String tips = Files.readString(Path.of("src/main/java/com/gtl/enhancedcore/common/util/MachineTooltips.java"));
        // 2026-10-25 用户定稿配色：洁净/重力能力行保持绿色，其余行白色，署名为动态彩虹。
        check(tips.contains("ChatFormatting.RED") && tips.contains("ChatFormatting.GREEN")
                        && tips.contains("ChatFormatting.WHITE") && tips.contains("TooltipPolicy.CREDIT_KEY"),
                "Adaptive MAX hatch tooltip uses the cleanroom styling and the shared credit row"); checks++;
        return checks;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
