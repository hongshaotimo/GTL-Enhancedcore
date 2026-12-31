package com.gtl.enhancedcore.integration.ae2;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.common.recipe.iv.SuperBufferLongBatch;
import com.gtladd.gtladditions.api.machine.IWidePatternSlot;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.world.item.ItemStack;

/** A fresh, bounded view. Never expose ADD's mutable Int128 or retain recipe input stacks. */
public final class WideSlotViews {
    private WideSlotViews() {}

    private interface Projection<K, V> {
        V key(K key, long amount);
    }

    public static <K extends AEKey> Object2LongOpenHashMap<K> amounts(IWidePatternSlot slot, Class<K> type) {
        return project(slot, type, (key, amount) -> key);
    }

    public static Object2LongOpenHashMap<ItemStack> items(IWidePatternSlot slot) {
        return project(slot, AEItemKey.class, (item, n) -> item.toStack((int) Math.min(Integer.MAX_VALUE, n)));
    }

    public static Object2LongOpenHashMap<FluidStack> fluids(IWidePatternSlot slot) {
        return project(slot, AEFluidKey.class, WideSlotViews::fluid);
    }

    public static FluidStack fluid(AEFluidKey key, long amount) {
        return FluidStack.create(key.getFluid(), amount, key.getTag());
    }

    private static <K extends AEKey, V> Object2LongOpenHashMap<V> project(IWidePatternSlot slot, Class<K> type,
                                                                        Projection<K, V> projection) {
        var result = new Object2LongOpenHashMap<V>();
        for (var it = slot.wideInputs().object2ObjectEntrySet().fastIterator(); it.hasNext();) {
            var entry = it.next();
            if (!type.isInstance(entry.getKey())) continue;
            long amount = SuperBufferLongBatch.available(entry.getValue());
            if (amount > 0) result.put(projection.key(type.cast(entry.getKey()), amount), amount);
        }
        return result;
    }
}
