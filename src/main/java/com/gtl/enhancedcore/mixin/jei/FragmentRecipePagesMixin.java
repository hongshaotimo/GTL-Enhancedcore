package com.gtl.enhancedcore.mixin.jei;

import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeWrapper;
import com.gtl.enhancedcore.client.gui.GtRecipeGrid;
import com.gtl.enhancedcore.common.recipe.WorldFragmentRecipes;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import java.util.HashMap;
import java.util.List;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawablesView;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.common.Internal;
import mezz.jei.common.util.ImmutableRect2i;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Give the native JEI card the compact grid's real size and keep its hover slots in sync. */
@Mixin(targets = "mezz.jei.library.gui.recipes.RecipeLayout", remap = false)
public abstract class FragmentRecipePagesMixin {
    @Shadow @Final private Object recipe;
    @Shadow private ImmutableRect2i area;
    @Shadow @Final @Mutable private ImmutableRect2i recipeTransferButtonArea;
    @Shadow public abstract IRecipeSlotDrawablesView getRecipeSlots();
    @Unique private GtRecipeGrid enhancedcore$grid;
    @Unique private List<Widget> enhancedcore$widgets;
    @Unique private List<IRecipeSlotDrawable> enhancedcore$outputs;
    @Unique private int enhancedcore$shownPage = -1;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void enhancedcore$sizeFragmentCard(CallbackInfo ci) {
        if (!(recipe instanceof GTRecipeWrapper wrapper) || !WorldFragmentRecipes.isFragmentType(wrapper.recipe.recipeType)
                || !(wrapper.getWidget() instanceof WidgetGroup root)) return;
        enhancedcore$grid = root.widgets.stream().filter(GtRecipeGrid.class::isInstance)
                .map(GtRecipeGrid.class::cast).findFirst().orElseThrow();
        recipeTransferButtonArea = recipeTransferButtonArea.addOffset(root.getSizeWidth() - area.getWidth(),
                root.getSizeHeight() - area.getHeight());
        area = new ImmutableRect2i(area.getX(), area.getY(), root.getSizeWidth(), root.getSizeHeight());
        for (var child : enhancedcore$grid.widgets) {
            if (!(child instanceof ButtonWidget button)) continue;
            boolean previous = (GtRecipeGrid.ID + ".previous").equals(button.getId());
            button.setButtonTexture((graphics, mouseX, mouseY, x, y, width, height) -> {
                var textures = Internal.getTextures();
                boolean hovered = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
                textures.getButtonForState(false, true, hovered).draw(graphics, (int) x, (int) y, width, height);
                var icon = previous ? textures.getArrowPrevious() : textures.getArrowNext();
                icon.draw(graphics, (int) x + (width - icon.getWidth()) / 2, (int) y + (height - icon.getHeight()) / 2);
            });
        }
        enhancedcore$widgets = enhancedcore$grid.pagedOutputs();
        var flatWidgets = wrapper.modularUI.getFlatWidgetCollection();
        // LDLib names the JEI slots by their index in the flat widget list.
        var named = new HashMap<String, IRecipeSlotDrawable>();
        for (var slot : getRecipeSlots().getSlots(RecipeIngredientRole.OUTPUT)) {
            slot.getSlotName().ifPresent(name -> named.put(name, slot));
        }
        enhancedcore$outputs = enhancedcore$widgets.stream().map(widget -> named.get("slot_" + flatWidgets.indexOf(widget))).toList();
        enhancedcore$showFragmentPage();
    }

    @Inject(method = "drawRecipe", at = @At("HEAD"), require = 1)
    private void enhancedcore$updateFragmentPage(GuiGraphics graphics, int mouseX, int mouseY, CallbackInfo ci) {
        if (enhancedcore$grid != null && enhancedcore$shownPage != enhancedcore$grid.outputPage()) enhancedcore$showFragmentPage();
    }

    @Unique
    private void enhancedcore$showFragmentPage() {
        enhancedcore$shownPage = enhancedcore$grid.outputPage();
        for (int i = 0; i < enhancedcore$widgets.size(); i++) {
            var widget = enhancedcore$widgets.get(i);
            var slot = enhancedcore$outputs.get(i);
            if (slot != null) slot.setPosition(widget.getPositionX(), widget.getPositionY());
        }
    }
}
