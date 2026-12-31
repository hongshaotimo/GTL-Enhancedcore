package com.gtl.enhancedcore.audit;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gtladd.gtladditions.api.machine.IWidePatternSlot;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperExtendedOutputPartMachine;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import com.gtladd.gtladditions.mixin.gtlcore.machine.part.SlotCacheManagerAccessor;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.material.Fluids;
import org.gtlcore.gtlcore.api.capability.IMERecipeHandler;
import org.gtlcore.gtlcore.common.item.VirtualIngredientBehavior;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEExtendedOutputPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.integration.ae2.handler.SlotCacheManager;
import org.gtlcore.gtlcore.integration.ae2.pattern.VirtualIngredientEncoding;
import org.gtlcore.gtlcore.utils.datastructure.Int128;

/** Runs on freshly placed, disconnected parts before the pattern and output fixtures populate them. */
final class DualCoreFluidChecks {
    private final AEFluidKey a = water("A"), b = water("B"), plain = AEFluidKey.of(Fluids.WATER);
    private final List<FluidIngredient> recipe = List.of(fluid(a, 11), fluid(b, 13), fluid(plain, 17));

    static void check(MEPatternBufferPartMachine normal, MESuperPatternBufferPartMachine wide,
                      MEExtendedOutputPartMachine output, MESuperExtendedOutputPartMachine superOutput) throws Exception {
        var test = new DualCoreFluidChecks();
        var wrapped = VirtualIngredientEncoding.wrapIfNotConsumed(new GenericStack(test.a, 1), Set.of(test.a));
        require(wrapped != null && wrapped.what() instanceof AEItemKey item
                && test.a.equals(VirtualIngredientBehavior.payloadFluidKey(item.toStack(1))), "virtual token NBT");
        Class.forName("org.gtlcore.gtlcore.api.item.tool.ae2.patternTool.Ae2GtmProcessingPattern");
        Class.forName("org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadRecipeTypeResolver$PatternSignature");
        test.inputs(normal);
        test.inputs(wide);
        test.outputs("Core patterns", normal.getMERecipeHandlerTraits().right(), normal.getBuffer());
        test.outputs("ADD patterns", wide.getMERecipeHandlerTraits().right(), wide.widePending());
        test.outputs("Core output", output.getMERecipeHandlerTraits().right(), output.getBuffer());
        test.outputs("ADD output", superOutput.getMERecipeHandlerTraits().right(), superOutput.widePending());
    }

    private static AEFluidKey water(String batch) {
        var tag = new CompoundTag();
        tag.putString("batch", batch);
        return AEFluidKey.of(Fluids.WATER, tag);
    }

    private static FluidIngredient fluid(AEFluidKey key, long amount) {
        return FluidIngredient.of(FluidStack.create(key.getFluid(), amount, key.getTag()));
    }

    private void inputs(MEPatternBufferPartMachine part) throws Exception {
        String name = part.getClass().getSimpleName();
        Object[] slots = part.getInternalInventory();
        Object slot = slots[0];
        Class<?> type = slots.getClass().getComponentType();
        var add = type.getMethod("add", AEKey.class, long.class);
        var handle = type.getMethod("handleFluidInternal", Object2LongMap.class, boolean.class);
        var manager = (SlotCacheManager) type.getMethod("getCacheManager").invoke(slot);
        var cache = ((SlotCacheManagerAccessor) manager).getFluidBestMatchCache();
        Map<?, ?> stock = slot instanceof IWidePatternSlot wide ? wide.wideInputs()
                : (Map<?, ?>) type.getMethod("getFluidInventory").invoke(slot);
        require(stock.isEmpty() && manager.serializeNBT().isEmpty(), name + " nonempty fixture");
        int circuit = manager.getCircuitCache();
        try {
            add.invoke(slot, a, 19L);
            add.invoke(slot, b, 41L);
            add.invoke(slot, plain, 53L);
            var stackMap = (Map<?, ?>) type.getMethod("getFluidStackInputMap").invoke(slot);
            var limit = (List<?>) type.getMethod("getLimitFluidStackInput").invoke(slot);
            for (var view : List.of(stackMap.keySet(), limit)) {
                var keys = new java.util.HashSet<AEFluidKey>();
                for (Object value : view) {
                    var stack = (FluidStack) value;
                    keys.add(AEFluidKey.of(stack.getFluid(), stack.getTag()));
                }
                require(keys.equals(Set.of(a, b, plain)), name + " crossed input views");
            }
            // Before the fix, loading this record could satisfy a tagged request with plain water.
            cache.put(recipe.get(0), plain);
            cache.put(recipe.get(1), b);
            manager.deserializeNBT(manager.serializeNBT());
            require(cache.get(recipe.get(0)) == null && b.equals(cache.get(recipe.get(1))), name + " cache reload");

            var left = new Object2LongOpenHashMap<FluidIngredient>();
            for (var ingredient : recipe) left.put(ingredient, ingredient.getAmount());
            for (int pass = 0; pass < 2; pass++) {
                require((boolean) handle.invoke(slot, left, true) && left.size() == 3, name + " simulate");
                amounts(name, stock, 19, 41, 53);
                require(a.equals(cache.get(recipe.get(0))) && b.equals(cache.get(recipe.get(1)))
                        && plain.equals(cache.get(recipe.get(2))), name + " crossed cache keys");
            }
            require((boolean) handle.invoke(slot, left, false) && left.isEmpty(), name + " consume");
            amounts(name, stock, 8, 28, 36);
            left.put(fluid(a, 9), 9L);
            left.put(fluid(b, 1), 1L);
            for (boolean simulate : new boolean[]{true, false}) {
                require(!(boolean) handle.invoke(slot, left, simulate) && left.size() == 2, name + " short A");
                amounts(name, stock, 8, 28, 36);
            }
        } finally {
            stock.clear();
            manager.clearAllCaches();
            if (circuit >= 0) manager.setCircuitCache(circuit);
        }
    }

    private void outputs(String name, IMERecipeHandler<FluidIngredient, FluidStack> handler, Map<?, ?> pending) {
        require(pending.isEmpty(), name + " nonempty fixture");
        try {
            // The public simulation skips the handler entirely when no filter is configured.
            require(handler.meHandleRecipeOutputInner(new ArrayList<>(recipe), true).isEmpty()
                    && pending.isEmpty(), name + " simulated output");
            require(handler.meHandleRecipeOutput(recipe, false).isEmpty(), name + " rejected output");
            amounts(name, pending, 11, 13, 17);
        } finally {
            pending.clear();
        }
    }

    private void amounts(String name, Map<?, ?> stock, long first, long second, long untagged) {
        require(stock.size() == 3 && amount(stock.get(a)) == first && amount(stock.get(b)) == second
                && amount(stock.get(plain)) == untagged, name + " unexpected fluid amounts " + stock);
    }

    private static long amount(Object value) {
        return value instanceof Int128 wide ? wide.longValue() : value instanceof Long n ? n : 0L;
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
