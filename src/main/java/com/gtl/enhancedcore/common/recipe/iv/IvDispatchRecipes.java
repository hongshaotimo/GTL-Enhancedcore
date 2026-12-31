package com.gtl.enhancedcore.common.recipe.iv;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gtl.enhancedcore.GTLEnhancedcore;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.recipe.ingredient.LongIngredient;

/**
 * An IV order must name at least one possible output. Narrow the search by that
 * material only. The live dispatcher still checks every candidate for machine
 * support, exact key (including NBT), catalyst state, quantities and ambiguity.
 */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class IvDispatchRecipes {
    private static final Map<GTRecipeType, IvDispatchRecipes> BY_TYPE = new IdentityHashMap<>();
    private static RecipeManager manager;
    private final List<GTRecipe> ordered;
    private final Map<Object, IntArrayList> outputs = new IdentityHashMap<>();
    private final IntArrayList dynamic = new IntArrayList();
    private final int proxyCount;

    private IvDispatchRecipes(Level level, GTRecipeType type) {
        ordered = IvBuffers.recipes(level, type);
        proxyCount = countProxies(type);
        for (int position = 0; position < ordered.size(); position++) {
            if (!index(ordered.get(position), position)) dynamic.add(position);
        }
    }

    /** Dynamic outputs stay in every search. Never roll a ranged or custom ingredient here. */
    private boolean index(GTRecipe recipe, int position) {
        for (var entry : recipe.outputs.entrySet()) {
            var cap = entry.getKey();
            for (var content : entry.getValue()) {
                Object value = content.content;
                if (cap == ItemRecipeCapability.CAP && value instanceof ItemStack stack) {
                    if (!stack.isEmpty()) add(stack.getItem(), position);
                } else if (cap == ItemRecipeCapability.CAP && value instanceof Ingredient ingredient) {
                    Ingredient inner = ingredient;
                    while (inner.getClass() == SizedIngredient.class || inner.getClass() == LongIngredient.class) {
                        inner = ((SizedIngredient) inner).getInner();
                        if (inner == null) return false;
                    }
                    if (inner.getClass() != Ingredient.class) return false;
                    for (var stack : inner.getItems()) if (!stack.isEmpty()) add(stack.getItem(), position);
                } else if (cap == FluidRecipeCapability.CAP && value != null && value.getClass() == FluidIngredient.class) {
                    for (var stack : ((FluidIngredient) value).getStacks()) {
                        if (!stack.isEmpty()) add(stack.getFluid(), position);
                    }
                } else return false;
            }
        }
        return true;
    }

    private void add(Object material, int position) {
        var list = outputs.computeIfAbsent(material, ignored -> new IntArrayList(1));
        if (list.isEmpty() || list.getInt(list.size() - 1) != position) list.add(position);
    }

    private static int countProxies(GTRecipeType type) {
        int size = 0;
        for (var recipes : type.getProxyRecipes().values()) size += recipes.size();
        return size;
    }

    public static List<GTRecipe> candidates(Level level, GTRecipeType type, Map<AEKey, Long> expected) {
        if (expected.isEmpty()) return List.of();
        var first = expected.keySet().iterator().next();
        Object material = first instanceof AEItemKey item ? item.getItem()
                : first instanceof AEFluidKey fluid ? fluid.getFluid() : null;
        if (material == null || !(level instanceof ServerLevel server) || !server.getServer().isSameThread())
            return IvBuffers.recipes(level, type);
        if (manager != level.getRecipeManager()) {
            clear();
            manager = level.getRecipeManager();
        }
        var catalogue = BY_TYPE.get(type);
        if (catalogue == null || catalogue.proxyCount != countProxies(type)) {
            catalogue = new IvDispatchRecipes(level, type);
            BY_TYPE.put(type, catalogue);
        }
        return catalogue.select(material);
    }

    // Merge by original ordinal. A recipe with both dynamic and static outputs occurs once.
    private List<GTRecipe> select(Object material) {
        var matches = outputs.get(material);
        int size = matches == null ? 0 : matches.size();
        if (dynamic.isEmpty()) {
            if (size == 0) return List.of();
            if (size == 1) return List.of(ordered.get(matches.getInt(0)));
        }
        var selected = new ArrayList<GTRecipe>(size + dynamic.size());
        int a = 0, b = 0;
        while (a < size || b < dynamic.size()) {
            int nextStatic = a < size ? matches.getInt(a) : Integer.MAX_VALUE;
            int nextDynamic = b < dynamic.size() ? dynamic.getInt(b) : Integer.MAX_VALUE;
            if (nextStatic <= nextDynamic) a++;
            if (nextDynamic <= nextStatic) b++;
            selected.add(ordered.get(Math.min(nextStatic, nextDynamic)));
        }
        return selected;
    }

    private static void clear() {
        BY_TYPE.clear();
        manager = null;
    }

    @SubscribeEvent
    public static void reload(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) clear();
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) { clear(); }
}
