package com.gtl.enhancedcore.common.ordertrace;

import static com.gtl.enhancedcore.common.ordertrace.TraceView.*;

import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.capability.recipe.*;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Read the exact, already evaluated condition of this job. Never re-run GT condition or chance hooks. */
final class TraceEvidence {
    private TraceEvidence() {}

    static Component name(AEKey key) {
        if (key instanceof AEItemKey item && IntCircuitBehaviour.isIntegratedCircuit(item.toStack()))
            return text("circuit", item.getDisplayName(), IntCircuitBehaviour.getCircuitConfiguration(item.toStack()));
        return key.getDisplayName();
    }

    static String condition(IvJob job, String fallback) {
        if (job.waitingDetail != null && job.waitingDetail.getContents() instanceof TranslatableContents c) {
            return switch (c.getKey()) {
                case "gtl_enhancedcore.diagnostic.iv_native_temperature" -> "heat";
                case "gtl_enhancedcore.diagnostic.iv_native_voltage" -> "voltage";
                case "gtl_enhancedcore.diagnostic.iv_native_research_missing",
                     "gtl_enhancedcore.diagnostic.iv_native_research_hatch" -> "research";
                case "gtl_enhancedcore.diagnostic.iv_native_wireless_offline",
                     "gtl_enhancedcore.diagnostic.grid_offline" -> "power_offline";
                default -> fallback;
            };
        }
        return fallback;
    }

    static Line conditionLine(IvJob job) {
        var detail = job.waitingDetail;
        if (detail == null) return new Line(Component.translatable(job.error));
        if (detail.getContents() instanceof TranslatableContents c) {
            var args = c.getArgs();
            if (args.length >= 2) {
                Component shortText = switch (c.getKey()) {
                    case "gtl_enhancedcore.diagnostic.iv_native_temperature" -> text("heat_detail", args[1], args[0]);
                    case "gtl_enhancedcore.diagnostic.iv_native_voltage" -> text("tier_detail", args[1], args[0]);
                    case "gtl_enhancedcore.diagnostic.iv_native_wireless_energy",
                         "gtl_enhancedcore.diagnostic.grid_power_detail" -> text("power_detail", args[0], args[1]);
                    case "gtl_enhancedcore.diagnostic.iv_native_power",
                         "gtl_enhancedcore.diagnostic.power_detail" -> args.length < 3 ? null : text("stored_power", args[0], args[2]);
                    case "gtl_enhancedcore.diagnostic.voltage_detail" -> args.length < 3 ? null : text("tier_detail", args[2], args[0]);
                    case "gtl_enhancedcore.diagnostic.iv_native_threads" -> text("threads", args[0], args[1]);
                    default -> null;
                };
                if (shortText != null) return new Line(null, shortText, detail, 0, 0);
            }
        }
        return new Line(detail);
    }

    /** Only report a specific deficit if even one isolated recipe requirement cannot be met.
     * Overlapping alternatives are left to the authoritative allocator. */
    static List<Line> fixed(MEPatternBufferPartMachine buffer, IvJob job) {
        var virtual = IvBuffers.availableVirtual(buffer, job);
        var shared = IvBuffers.sharedCatalysts(buffer);
        int checked = 0;
        for (var group : job.recipe.inputs.entrySet()) for (var content : group.getValue()) {
            if (++checked > 64) return List.of();
            if (content.chance != 0) continue;
            AEKey key;
            long needed;
            if (group.getKey() == ItemRecipeCapability.CAP) {
                var ingredient = ItemRecipeCapability.CAP.of(content.content);
                var stacks = ingredient.getItems();
                if (stacks.length != 1 || stacks[0].isEmpty()) continue;
                key = AEItemKey.of(stacks[0]);
                needed = IvRecipeInputs.itemAmount(ingredient);
            } else if (group.getKey() == FluidRecipeCapability.CAP) {
                var ingredient = FluidRecipeCapability.CAP.of(content.content);
                var stacks = ingredient.getStacks();
                if (stacks.length != 1 || stacks[0].isEmpty()) continue;
                key = IvRecipeInputs.fluidKey(stacks[0]);
                needed = ingredient.getAmount();
            } else continue;
            if (needed <= 0 || IvRecipeInputs.plan(Map.of(group.getKey(), List.of(content)),
                    job.inventory, virtual, 1) != null) continue;
            return List.of(new Line(key, text("required", name(key), amount(key, needed))),
                    new Line(text("shared", amount(key, shared.getOrDefault(key, 0L)),
                            amount(key, job.inventory.getOrDefault(key, 0L)))));
        }
        return List.of();
    }
}
