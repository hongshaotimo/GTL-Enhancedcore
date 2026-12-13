package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.gtl.enhancedcore.common.registration.GridEnergyHatches;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = SimplePredicate.class, remap = false)
public abstract class GridEnergyHatchCandidatesMixin {
    @ModifyReturnValue(method = "getCandidates", at = @At("RETURN"), require = 1)
    private List<ItemStack> enhancedcore$hideRetiredCandidates(List<ItemStack> candidates) {
        if (!GridEnergyHatches.enabled()) return candidates;
        var gridStacks = new LinkedHashMap<Item, ItemStack>();
        boolean changed = false;
        for (var candidate : candidates) {
            var id = ForgeRegistries.ITEMS.getKey(candidate.getItem());
            var replacement = id == null ? null : GridEnergyHatches.replacement(id.toString());
            if (replacement == null) {
                gridStacks.putIfAbsent(candidate.getItem(), candidate);
            } else {
                changed = true;
                var grid = ForgeRegistries.ITEMS.getValue(replacement);
                gridStacks.putIfAbsent(grid, new ItemStack(grid, candidate.getCount()));
            }
        }
        return changed ? List.copyOf(gridStacks.values()) : candidates;
    }
}
