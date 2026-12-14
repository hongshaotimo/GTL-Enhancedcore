package com.gtl.enhancedcore.mixin.gtlcore;

import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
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
}
