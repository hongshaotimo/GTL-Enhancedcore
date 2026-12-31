package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultLedger.*;

import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.grid.GridInsights;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.gtlcore.gtlcore.api.machine.computation.ComputationAmounts;
import org.gtlcore.gtlcore.api.recipe.RecipeResult;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

final class FaultFacts {
    private FaultFacts() {}
    static String text(Object value) {
        if (value == null) return "";
        var s = value.toString();
        return s.length() <= 280 ? s : "";
    }
    static boolean bounded(AEKey key) {
        if (key instanceof AEItemKey item) return item.getTag() == null || item.getTag().sizeInBytes() <= 4096;
        if (key instanceof AEFluidKey fluid) return fluid.getTag() == null || fluid.getTag().sizeInBytes() <= 4096;
        return false;
    }
    static Scene capture(MetaMachine m, IvJob j, RecipeLogic logic, AEKey key, MEPatternBufferPartMachine source,
                         GTRecipe attempted, Phase phase) {
        GTRecipe recipe = attempted != null ? attempted : j != null ? j.recipe : logic == null ? null : logic.getLastRecipe();
        var sampled = j == null ? null : FaultPeers.snapshot(m, j);
        boolean paid = j != null ? j.active() || j.pendingOperations > 0
                : phase != Phase.PREPARE && logic != null && recipe != null && logic.getDuration() > 0;
        long actual = j != null ? j.active() ? j.parallel : j.pendingOperations > 0 ? j.pendingOperations : -1
                : !paid ? -1 : logic instanceof com.gtl.enhancedcore.common.production.OrdinaryEvents.Batch b
                ? b.production$parallel(recipe) : recipe.data.contains("gtlcore:actual_parallels")
                ? recipe.data.getLong("gtlcore:actual_parallels") : recipe.parallels;
        if (actual <= 0) actual = -1;
        long reserved = j != null && j.nativeCapacity > 0 ? j.nativeCapacity : -1;
        long batch = 0;
        if (sampled != null && paid && j.id.equals(sampled.task())) {
            batch = sampled.batch();
            if (sampled.reserved() != null) reserved = sampled.reserved();
            if (actual < 0 && sampled.actual() != null) actual = sampled.actual();
        }
        long progress = -1, total = -1;
        String unit = "t";
        if (j != null && j.nativeRecipe != null && j.nativeRecipe.data.getBoolean("duration_is_total_cwu")) {
            progress = j.nativeComputation.completed();
            total = ComputationAmounts.total(j.nativeRecipe);
            unit = "CWU";
        } else if (recipe != null && recipe.data.getBoolean("duration_is_total_cwu")) {
            unit = "CWU"; // Never infer research progress from ordinary elapsed ticks.
        } else if (paid) {
            progress = j != null ? j.elapsed : logic.getProgress();
            total = j != null ? j.duration : logic.getDuration();
        }
        var link = FaultPeers.link(m, j, source);
        String origin = j == null ? "ordinary" : j.producer != null ? "passive" : link != null ? "ae" : "job";
        return new Scene(text(GridInsights.customName(m)), recipe == null ? "" : text(recipe.id),
                recipe == null || recipe.recipeType == null ? "" : text(recipe.recipeType.registryName),
                key == null ? "" : text(key.getId()), origin, j == null ? -1 : j.slot,
                batch, actual, reserved, progress, total, unit, paid, link, FaultRuntime.zone, FaultRuntime.epoch);
    }

    // Only structured reason keys and raw numbers supplied by the failed operation are trusted.
    static TranslatableContents detail(Component value) {
        if (value == null) return null;
        if (value.getContents() instanceof TranslatableContents wrapper
                && wrapper.getKey().equals("gtl_enhancedcore.diagnostic.condition_detail")
                && wrapper.getArgs().length == 1 && wrapper.getArgs()[0] instanceof Component nested) value = nested;
        if (!(value.getContents() instanceof TranslatableContents t)) return null;
        // GTRecipe#checkConditions appends the actual condition tooltip as a sibling of its failure header.
        if (t.getKey().equals("gtceu.recipe_logic.condition_fails") && value.getSiblings().size() <= 4)
            for (var sibling : value.getSiblings()) if (sibling.getContents() instanceof TranslatableContents why) return why;
        return t;
    }
    static Reason cause(String refusal, TranslatableContents detail) {
        String key = detail == null ? refusal : detail.getKey();
        return switch (key) {
            case "gtl_enhancedcore.diagnostic.iv_native_temperature", "gtl_enhancedcore.dt3.temperature" -> Reason.TEMPERATURE;
            case "gtl_enhancedcore.diagnostic.iv_native_wireless_offline", "gtl_enhancedcore.diagnostic.grid_offline" -> Reason.GRID_OFFLINE;
            case "gtl_enhancedcore.diagnostic.iv_native_wireless_energy", "gtl_enhancedcore.diagnostic.grid_power_detail" ->
                    below(detail, 0, 1) ? Reason.GRID_LOW : Reason.GRID_PAYMENT;
            case "gtl_enhancedcore.diagnostic.iv_native_power", "gtl_enhancedcore.diagnostic.power_detail" ->
                    below(detail, 0, 1) ? Reason.INPUT_RATE : below(detail, 0, 2) ? Reason.ENERGY : Reason.PAYMENT;
            case "gtl_enhancedcore.diagnostic.iv_native_research_missing", "gtl_enhancedcore.diagnostic.iv_native_research_hatch" -> Reason.RESEARCH;
            case "gtl_enhancedcore.diagnostic.iv_native_voltage", "gtl_enhancedcore.diagnostic.voltage_detail" -> Reason.VOLTAGE;
            case "gtl_enhancedcore.diagnostic.computation", "gtceu.recipe.insufficient_computation" -> Reason.COMPUTATION;
            case "gtl_enhancedcore.diagnostic.energy_output" -> Reason.GENERATION;
            case "gtl_enhancedcore.diagnostic.iv_native_loading" -> Reason.PARTS;
            case "gtl_enhancedcore.diagnostic.wireless_owner" -> Reason.GRID_OWNER;
            case "gtl_enhancedcore.diagnostic.fluid" -> Reason.FLUID;
            case "gtl_enhancedcore.diagnostic.iv_native_modifier" -> Reason.RECIPE;
            case "gtceu.recipe.cleanroom", "gtceu.recipe.condition.cleanroom", "gtceu.recipe.condition.cleanroom.display_name" -> Reason.CLEANROOM;
            case "recipe.condition.dimension.tooltip", "gtceu.recipe.condition.dimension", "gtceu.recipe.condition.dimension.display_name" -> Reason.DIMENSION;
            case "gtlcore.condition.gravity", "gtlcore.condition.zero_gravity", "gtlcore.recipe.condition.gravity" -> Reason.GRAVITY;
            default -> switch (refusal) {
                case "gtl_enhancedcore.diagnostic.iv_catalyst" -> Reason.INGREDIENT;
                case "gtl_enhancedcore.diagnostic.iv_failure" -> Reason.HALTED;
                case "gtl_enhancedcore.diagnostic.iv_lock" -> Reason.LOCK;
                case "gtl_enhancedcore.diagnostic.iv_ae" -> Reason.ME_OFFLINE;
                case "gtl_enhancedcore.diagnostic.voltage" -> Reason.VOLTAGE;
                case "gtl_enhancedcore.diagnostic.power" -> Reason.SUPPLY;
                default -> Reason.CONDITION;
            };
        };
    }

    private static String number(TranslatableContents detail, int i) {
        if (detail == null || detail.getArgs().length <= i) return "";
        var arg = detail.getArgs()[i];
        if (!(arg instanceof Number || arg instanceof String)) return "";
        String n = text(arg);
        for (int p = 0; p < n.length(); p++) if (n.charAt(p) < '0' || n.charAt(p) > '9') return "";
        return n;
    }
    private static boolean below(TranslatableContents value, int wanted, int available) {
        if (value == null || value.getArgs().length <= Math.max(wanted, available)) return false;
        var args = value.getArgs();
        if (integral(args[wanted]) && integral(args[available])) {
            long a = ((Number)args[wanted]).longValue(), b = ((Number)args[available]).longValue();
            return b >= 0 && a > b;
        }
        String a = number(value, wanted), b = number(value, available);
        return !a.isEmpty() && !b.isEmpty() && (a.length() > b.length() || a.length() == b.length() && a.compareTo(b) > 0);
    }
    private static boolean integral(Object v) {
        return v instanceof Long || v instanceof Integer || v instanceof Short || v instanceof Byte;
    }
    private static boolean same(String digits, Object arg) {
        if (arg instanceof String s) return digits.equals(s);
        if (!integral(arg) || digits.isEmpty()) return false;
        long n = ((Number)arg).longValue();
        if (n < 0) return false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            if (digits.charAt(i) - '0' != n % 10) return false;
            n /= 10;
        }
        return n == 0;
    }
    private static Reading amount(TranslatableContents value, int need, int have, String unit, Reading previous) {
        var args = value.getArgs();
        if (previous != null && previous.unit().equals(unit) && args.length > Math.max(need, have)
                && same(previous.required(), args[need]) && same(previous.available(), args[have])) return previous;
        return Reading.amount(number(value, need), number(value, have), unit);
    }
    static Reading read(TranslatableContents value, Reason cause, Reading previous) {
        if (value == null) return Reading.NONE;
        return switch (value.getKey()) {
            case "gtl_enhancedcore.diagnostic.iv_native_temperature" -> amount(value, 0, 1, "K", previous);
            case "gtl_enhancedcore.diagnostic.iv_native_voltage" -> amount(value, 0, 1, "tier", previous);
            case "gtl_enhancedcore.diagnostic.voltage_detail" -> amount(value, 1, 3, "EU/t", previous);
            case "gtl_enhancedcore.diagnostic.iv_native_wireless_energy", "gtl_enhancedcore.diagnostic.grid_power_detail" ->
                    amount(value, 0, 1, "EU", previous);
            case "gtl_enhancedcore.diagnostic.iv_native_power", "gtl_enhancedcore.diagnostic.power_detail" ->
                    cause == Reason.INPUT_RATE ? amount(value, 0, 1, "EU/t", previous)
                    : amount(value, 0, 2, "EU", previous);
            default -> Reading.NONE;
        };
    }

    static Reason working(RecipeResult result) {
        if (result == null || result.isSuccess() || result.equals(RecipeResult.FAIL_FIND)) return Reason.STALLED;
        if (result.equals(RecipeResult.FAIL_VOLTAGE_TIER)) return Reason.VOLTAGE;
        if (result.equals(RecipeResult.FAIL_NO_ENOUGH_EU_IN)) return Reason.ENERGY;
        if (result.equals(RecipeResult.FAIL_NO_ENOUGH_EU_OUT)) return Reason.GENERATION;
        if (result.equals(RecipeResult.FAIL_OUTPUT)) return Reason.OUTPUT;
        if (result.equals(RecipeResult.FAIL_INPUT)) return Reason.CONTINUOUS;
        if (result.equals(RecipeResult.FAIL_LACK_FLUID)) return Reason.FLUID;
        if (result.equals(RecipeResult.FAIL_NO_ENOUGH_CWU_IN)) return Reason.COMPUTATION;
        if (result.equals(RecipeResult.FAIL_NO_FIND_RESEARCHED)) return Reason.RESEARCH;
        if (result.equals(RecipeResult.FAIL_NO_ENOUGH_TEMPERATURE)) return Reason.TEMPERATURE;
        if (result.equals(RecipeResult.FAIL_NO_SKYLIGHT)) return Reason.ENVIRONMENT;
        return cause("", detail(result.reason()));
    }
}
