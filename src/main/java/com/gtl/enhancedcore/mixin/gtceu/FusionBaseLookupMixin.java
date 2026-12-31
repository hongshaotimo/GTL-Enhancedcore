package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.api.recipe.lookup.AbstractMapIngredient;
import com.gregtechceu.gtceu.api.recipe.lookup.MapItemStackIngredient;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraftforge.common.crafting.CompoundIngredient;
import net.minecraftforge.common.crafting.PartialNBTIngredient;
import net.minecraftforge.common.crafting.StrictNBTIngredient;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/** Index the fresh or dismantled LuV base produced by FusionCoreRecipes. */
@Mixin(value = ItemRecipeCapability.class, remap = false)
public abstract class FusionBaseLookupMixin {
    @ModifyReturnValue(method = "convertToMapIngredient(Ljava/lang/Object;)Ljava/util/List;",
            at = @At("RETURN"), require = 1)
    private List<AbstractMapIngredient> enhanced$indexFusionBase(List<AbstractMapIngredient> keys, Object input) {
        if (!keys.isEmpty() || !(input instanceof SizedIngredient sized)
                || !(sized.getInner() instanceof CompoundIngredient alternatives)) return keys;
        var children = alternatives.getChildren();
        if (children.size() != 2) return keys;
        var parts = children.iterator();
        if (!(parts.next() instanceof StrictNBTIngredient fresh)
                || !(parts.next() instanceof PartialNBTIngredient dismantled)) return keys;
        var plain = fresh.getItems();
        var tagged = dismantled.getItems();
        if (plain.length != 1 || tagged.length != 1 || plain[0].hasTag()
                || plain[0].getItem() != tagged[0].getItem()
                || !"gtl_enhancedcore:fusion_reactor_series".equals(
                        String.valueOf(ForgeRegistries.ITEMS.getKey(plain[0].getItem())))) return keys;
        var tag = tagged[0].getTag();
        if (tag == null || tag.getCompound("gtladditionsStructureTier").getInt("unlocked") != 1) return keys;

        // Untagged stacks have no NBT index. GT's item key calls the original OR predicate
        // against the held stack, including its tier and payment data, before matching.
        // GTRecipeLookup replaces keys in place when it interns recipe ingredients.
        keys.add(new MapItemStackIngredient(plain[0], alternatives));
        return keys;
    }
}
