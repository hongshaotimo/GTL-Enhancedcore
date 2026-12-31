package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEFluidKey;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
import java.util.Objects;
import org.gtlcore.gtlcore.integration.ae2.handler.SlotCacheManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Match caches usually stay empty. Start small without changing stock maps or key strategies. */
@Mixin(value = SlotCacheManager.class, remap = false)
public abstract class PatternSlotMatchCacheMixin {
    @Redirect(method = "<init>()V", at = @At(value = "NEW", target =
            "(Lit/unimi/dsi/fastutil/Hash$Strategy;)Lit/unimi/dsi/fastutil/objects/Object2ObjectOpenCustomHashMap;"),
            require = 2, allow = 2)
    private <K, V> Object2ObjectOpenCustomHashMap<K, V> enhancedcore$smallMatchCache(Hash.Strategy<K> strategy) {
        return new Object2ObjectOpenCustomHashMap<>(0, strategy);
    }

    // A stale cached key could select plain fluid without consulting the matching code.
    // Core already skips null entries. Rebuild just the invalid hint on the next lookup.
    @ModifyExpressionValue(method = "deserializeNBT(Lnet/minecraft/nbt/CompoundTag;)V", at = @At(value = "INVOKE",
            target = "Lappeng/api/stacks/AEFluidKey;fromTag(Lnet/minecraft/nbt/CompoundTag;)Lappeng/api/stacks/AEFluidKey;"),
            require = 1, allow = 1)
    private AEFluidKey enhancedcore$validateFluidHint(AEFluidKey key, @Local FluidIngredient ingredient) {
        return ingredient != null && key != null && Objects.equals(ingredient.getNbt(), key.getTag()) ? key : null;
    }
}
