package com.gtl.enhancedcore.client.materialtrace;

import appeng.api.stacks.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.*;
import mezz.jei.api.*;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.forge.ForgeTypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.gui.recipes.RecipesGui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;

/** Optional client plugin. A bucket is an item. Only an actual JEI fluid becomes an AEFluidKey. */
@JeiPlugin
public final class MaterialJei implements IModPlugin {
    @Override public ResourceLocation getPluginUid() { return GTLEnhancedcore.id("material_trace"); }
    @Override public void onRuntimeAvailable(IJeiRuntime runtime) {
        MaterialClient.jei = (screen, x, y) -> focused(runtime, screen, x, y);
    }
    @Override public void onRuntimeUnavailable() {
        MaterialClient.jei = null;
        lastArea = null;
        content = null;
    }
    private static mezz.jei.common.util.ImmutableRect2i lastArea;
    private static net.minecraft.client.renderer.Rect2i content;
    /** Keep JEI category tabs, catalyst column, option buttons and surrounding item lists untouched. */
    static net.minecraft.client.renderer.Rect2i bounds(Screen screen) {
        if (!(screen instanceof RecipesGui gui)) return null;
        var area = gui.getArea();
        if (area == null || area.getWidth() < 168 || area.getHeight() < 128) return null;
        if (!area.equals(lastArea)) {
            lastArea = area;
            content = new net.minecraft.client.renderer.Rect2i(area.getX() + 6, area.getY() + 19,
                    area.getWidth() - 12, area.getHeight() - 25);
        }
        return content;
    }
    private static void add(Set<AEKey> keys, ITypedIngredient<?> value) {
        if (keys.size() >= 256) return;
        if (value.getType() == VanillaTypes.ITEM_STACK) value.getIngredient(VanillaTypes.ITEM_STACK)
                .filter(stack -> !stack.isEmpty() && stack.getDamageValue() != 32767)
                .ifPresent(stack -> keys.add(AEItemKey.of(stack)));
        else if (value.getType() == ForgeTypes.FLUID_STACK) value.getIngredient(ForgeTypes.FLUID_STACK)
                .filter(stack -> !stack.isEmpty()).ifPresent(stack -> keys.add(AEFluidKey.of(stack.getFluid(), stack.getTag())));
    }
    private static List<AEKey> focused(IJeiRuntime runtime, Screen screen, int x, int y) {
        var keys = new LinkedHashSet<AEKey>();
        if (screen instanceof RecipesGui gui) {
            var slot = gui.getRecipeLayoutUnderMouse(x, y).flatMap(l -> l.getRecipeLayout().getSlotUnderMouse(x, y));
            if (slot.isPresent()) {
                var view = slot.get().slot();
                view.getDisplayedIngredient().ifPresent(i -> add(keys, i));
                view.getAllIngredients().limit(256).forEach(i -> add(keys, i));
            }
            if (keys.isEmpty()) {
                gui.getIngredientUnderMouse(VanillaTypes.ITEM_STACK)
                        .filter(i -> !i.isEmpty() && i.getDamageValue() != 32767)
                        .ifPresent(i -> keys.add(AEItemKey.of(i)));
                gui.getIngredientUnderMouse(ForgeTypes.FLUID_STACK).filter(i -> !i.isEmpty())
                        .ifPresent(i -> keys.add(AEFluidKey.of(i.getFluid(), i.getTag())));
            }
        }
        if (keys.isEmpty()) runtime.getIngredientListOverlay().getIngredientUnderMouse().ifPresent(i -> add(keys, i));
        if (keys.isEmpty()) runtime.getBookmarkOverlay().getIngredientUnderMouse().ifPresent(i -> add(keys, i));
        keys.remove(null);
        return List.copyOf(keys);
    }
}
