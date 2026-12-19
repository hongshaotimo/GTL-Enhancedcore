package com.gtl.enhancedcore.mixin.performance;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** GTLCore 1.2.3.4. Preserve the full neighbor table, its iteration order, and the exact-state pass. */
@Mixin(value = AdvancedBlockPattern.class, remap = false)
public abstract class TerminalPlacementIndexMixin {
    // A hit in this per-build identity map was admitted by GTLCore's own fixed-supplier
    // registry. Avoid re-locking its global synchronized weak map for every casing. Misses
    // (including every dynamic supplier) still go through the unchanged admission logic.
    @WrapMethod(method = "buildCandidates", remap = false)
    private static BlockInfo[] enhanced$knownCandidates(Map<Supplier<BlockInfo[]>, BlockInfo[]> cache,
            Supplier<BlockInfo[]> supplier, Operation<BlockInfo[]> original) {
        var cached = cache.get(supplier);
        return cached == null ? original.call(cache, supplier) : cached;
    }

    // The second add is only the successful BlockItem branch. Its return is discarded. The
    // set is first read at the very end, and only to decide whether to reset a BlockState's
    // FACING or HORIZONTAL_FACING. The fluid branch and MetaMachine facing path are independent.
    @WrapOperation(method = "autoBuild", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lit/unimi/dsi/fastutil/objects/ObjectOpenHashSet;add(Ljava/lang/Object;)Z"),
            require = 1, allow = 1)
    private boolean enhanced$rememberPlacement(ObjectOpenHashSet<Object> placed, Object key,
            Operation<Boolean> original, @Share("placedPosition") LocalRef<Object> position) {
        position.set(key);
        return true;
    }

    // Immediately after place, GTLCore stores either a MetaMachine (put #3) or the observed
    // BlockState (put #4). Each cell owns a fresh immutable BlockPos, including failed attempts.
    @WrapOperation(method = "autoBuild", at = @At(value = "INVOKE", ordinal = 4,
            target = "Lit/unimi/dsi/fastutil/objects/Object2ObjectOpenHashMap;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
            require = 1, allow = 1)
    private Object enhanced$indexDirectionalPlacement(Object2ObjectOpenHashMap<Object, Object> neighbors,
            Object key, Object value, Operation<Object> original, @Local ObjectOpenHashSet<Object> placed,
            @Share("placedPosition") LocalRef<Object> position) {
        if (position.get() == key && value instanceof BlockState state
                && (state.hasProperty(BlockStateProperties.FACING) || state.hasProperty(BlockStateProperties.HORIZONTAL_FACING))) {
            placed.add(key);
        }
        position.set(null);
        return original.call(neighbors, key, value);
    }
}
