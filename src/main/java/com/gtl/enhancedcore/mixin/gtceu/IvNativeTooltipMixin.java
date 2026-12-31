package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.machine.LargeGasCollectorMachine;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import com.gtl.enhancedcore.common.structure.MegastructureMaintenancePolicy;
import com.gtl.enhancedcore.common.structure.SpaceElevatorMaintenance;
import com.gtl.enhancedcore.common.util.MachineTooltips;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(value = MachineDefinition.class, remap = false)
public abstract class IvNativeTooltipMixin {
    @ModifyReturnValue(method = "getTooltipBuilder", at = @At("RETURN"))
    private BiConsumer<ItemStack, List<Component>> iv$tooltip(BiConsumer<ItemStack, List<Component>> upstream) {
        var definition = (MachineDefinition)(Object)this;
        var id = definition.getId();
        if (id == null) return upstream;
        if (id.getNamespace().equals("gtceu") && id.getPath().equals("large_gas_collector")) {
            return MachineTooltips.modify(upstream, "large_gas_collector",
                    java.util.Map.of("tooltip.gtl_enhancedcore.large_gas_collector.threads",
                            new Object[]{LargeGasCollectorMachine.CROSS_RECIPE_THREADS}));
        }
        if (id.getNamespace().equals("gtceu") && id.getPath().equals("wood_distillation")) {
            String threadLine = "tooltip.gtl_enhancedcore.wood_distillation.threads";
            upstream = MachineTooltips.modify(upstream, "wood_distillation",
                    java.util.Map.of(threadLine,
                            new Object[]{com.gtl.enhancedcore.common.machine.WoodDistillationMutableMachine.CROSS_RECIPE_THREADS}));
            return upstream;
        }
        if (id.getNamespace().equals("gtceu") && id.getPath().equals("eye_of_harmony")) {
            var base = MachineTooltips.modify(upstream, "harmony_add",
                    java.util.Map.of("tooltip.gtl_enhancedcore.harmony_add.threads",
                            new Object[]{com.gtl.enhancedcore.common.recipe.HarmonyAddRecipes.THREADS}));
            return enhanced$feedbackScopedRow(base, "tooltip.gtl_enhancedcore.harmony_add.threads",
                    Component.translatable("tooltip.gtl_enhancedcore.harmony_add.parallel",
                            com.gtl.enhancedcore.common.recipe.HarmonyAddRecipes.PARALLEL), false);
        }
        if (id.getNamespace().equals("gtceu") && id.getPath().equals("space_cosmic_probe_receivers")) {
            var base = MachineTooltips.modifyWithRecipes(upstream, "add_threads", definition.getRecipeTypes());
            return enhanced$feedbackScopedRow(base, "tooltip.gtl_enhancedcore.add_threads.threads",
                    Component.translatable("tooltip.gtl_enhancedcore.probe_add_threads.threads"), true);
        }
        // ADD-only machines do not use the IV isolation page.
        if (IvMachineScope.addThreadOnly(id)) {
            upstream = MachineTooltips.modifyWithRecipes(upstream,
                    "add_threads", definition.getRecipeTypes());
            return upstream;
        }
        boolean qft = id.getNamespace().equals("gtceu") && id.getPath().equals("qft");
        // QFT gains a port only on its replacement blueprint. Shockburst also gains it on native geometry.
        boolean maintenance = MegastructureMaintenancePolicy.matches(id.getNamespace(), id.getPath())
                && (!qft || MachineOverrideConfig.current().replaceOriginalStructures());
        boolean isolated = IvMachineScope.nativeTarget(id);
        boolean elevator = SpaceElevatorMaintenance.matches(id);
        if (qft) {
            upstream = MachineTooltips.modifyWithRecipes(upstream, "qft", definition.getRecipeTypes());
        } else if (isolated) {
            upstream = MachineTooltips.modifyNative(upstream, id.getPath(), definition.getRecipeTypes());
        }
        if (maintenance) {
            upstream = MachineTooltips.modifyWithRecipes(upstream, "optional_maintenance", definition.getRecipeTypes());
        }
        if (elevator) {
            upstream = MachineTooltips.modifyWithRecipes(upstream, "forbidden_maintenance", definition.getRecipeTypes());
        }
        return upstream;
    }
    @org.spongepowered.asm.mixin.Unique
    private static BiConsumer<ItemStack, List<Component>> enhanced$feedbackScopedRow(
            BiConsumer<ItemStack, List<Component>> base, String anchor, Component row, boolean replace) {
        return (stack, lines) -> {
            int start = lines.size();
            base.accept(stack, lines);
            for (int i = start; i < lines.size(); i++) {
                if (!MachineTooltips.containsKey(lines.get(i), anchor)) continue;
                if (replace) lines.set(i, row.copy());
                else lines.add(i + 1, row.copy());
                return;
            }
            lines.add(row.copy());
        };
    }
}
