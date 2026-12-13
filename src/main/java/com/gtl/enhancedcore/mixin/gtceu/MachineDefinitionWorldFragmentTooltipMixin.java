package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gtl.enhancedcore.common.recipe.WorldFragmentRecipes;
import com.gtl.enhancedcore.common.util.MachineTooltips;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

@Mixin(value = MachineDefinition.class, remap = false)
public abstract class MachineDefinitionWorldFragmentTooltipMixin {
    @ModifyReturnValue(method = "getTooltipBuilder", at = @At("RETURN"))
    private BiConsumer<ItemStack, List<Component>> enhancedcore$worldFragmentTooltip(
            BiConsumer<ItemStack, List<Component>> upstream) {
        var definition = (MachineDefinition) (Object) this;
        var id = definition.getId();
        if (id == null) return upstream;
        var path = id.getPath();
        if (id.getNamespace().equals("gtladditions") && path.equals("macro_atomic_resonant_fragment_stripper")
                && Arrays.stream(definition.getRecipeTypes()).anyMatch(WorldFragmentRecipes::isFragmentType)) {
            return MachineTooltips.modifyWithRecipes(upstream, "large_world_fragment_collector", definition.getRecipeTypes());
        }
        if (!id.getNamespace().equals("gtceu")) return upstream;
        if (path.equals("large_fragment_world_collection_machine")) {
            return MachineTooltips.modifyWithRecipes(upstream, "large_world_fragment_collector", definition.getRecipeTypes());
        }
        if (path.endsWith("_fragment_world_collection_machine")
                && path.equals(GTValues.VN[definition.getTier()].toLowerCase(Locale.ROOT) + "_fragment_world_collection_machine")) {
            return MachineTooltips.modifyWithRecipes(upstream, "world_fragment_collector", definition.getRecipeTypes());
        }
        return upstream;
    }
}
