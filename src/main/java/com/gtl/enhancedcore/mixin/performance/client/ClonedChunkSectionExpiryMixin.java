package com.gtl.enhancedcore.mixin.performance.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.longs.Long2ReferenceLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceCollection;
import java.util.function.Predicate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Embeddium 0.3.31 timestamps each entry when acquire moves it to the end. */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.world.cloned.ClonedChunkSectionCache", remap = false)
public abstract class ClonedChunkSectionExpiryMixin {
    @Shadow @Final private Long2ReferenceLinkedOpenHashMap<Object> positionToEntry;

    @WrapOperation(method = "cleanup()V", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/objects/ReferenceCollection;removeIf(Ljava/util/function/Predicate;)Z"),
            require = 1)
    private boolean enhancedcore$expireOldestFirst(ReferenceCollection<Object> entries, Predicate<Object> expired,
                                                  Operation<Boolean> original) {
        // cleanup and acquire use the same lock; invalidate only removes a key. Keep the
        // native expiry predicate, but stop at the first live entry instead of scanning all 512.
        boolean removed = false;
        while (!positionToEntry.isEmpty() && expired.test(positionToEntry.get(positionToEntry.firstLongKey()))) {
            positionToEntry.removeFirst();
            removed = true;
        }
        return removed;
    }
}
