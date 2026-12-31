package com.gtl.enhancedcore.client.gui;

import com.google.common.collect.Table;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.recipe.ui.GTRecipeTypeUI;
import java.util.function.DoubleSupplier;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.SlotWidget;
import com.lowdragmc.lowdraglib.misc.ItemStackTransfer;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;

import com.gtl.enhancedcore.common.recipe.FusionConsumerBills;
import java.util.regex.Pattern;

/** Preserve the native recipe card/research widgets, and append only missing native item slots. */
public final class FusionBillRecipeUi {
    private FusionBillRecipeUi() {}
    public static boolean isOverflowTarget(GTRecipe recipe) {
        return FusionConsumerBills.applies(recipe.id)
                && recipe.getInputContents(ItemRecipeCapability.CAP).size()
                > recipe.recipeType.getMaxInputs(ItemRecipeCapability.CAP);
    }
    public static int expand(GTRecipe recipe, WidgetGroup template,
            Table<IO, RecipeCapability<?>, Object> storages, DoubleSupplier progress) {
        if (!isOverflowTarget(recipe)) return 0;
        var cap = ItemRecipeCapability.CAP;
        var prefix = cap.slotName(IO.IN) + "_";
        int count = recipe.getInputContents(cap).size();
        var holder = new GTRecipeTypeUI.RecipeHolder(progress, storages, recipe.data.copy(), recipe.conditions, false, false);
        Object storage = storages.get(IO.IN, cap);
        // An assembly template's last input ID is reserved for research media. When the
        // recipe contains more material stacks, stock setup initially binds that slot to
        // an ordinary item. Move its logical index to the end of the real material bill
        // and reapply the native recipe-holder research condition before adding the tail.
        if (recipe.recipeType.isHasResearchSlot()) {
            String researchId = cap.slotName(IO.IN, recipe.recipeType.getMaxInputs(cap));
            for (var widget : template.getWidgetsById(Pattern.compile("^" + Pattern.quote(researchId) + "$"))) {
                if (!(widget instanceof SlotWidget research)) continue;
                research.setId(cap.slotName(IO.IN, count));
                research.setHandlerSlot(new ItemStackTransfer(1), 0);
                cap.applyWidgetInfo(research, count, true, IO.IN, holder, recipe.recipeType, recipe, null, storage);
            }
        }
        var present = new boolean[count];
        for (Widget widget : template.getWidgetsById(Pattern.compile("^" + Pattern.quote(prefix) + "[0-9]+$"))) {
            int index = Integer.parseInt(widget.getId().substring(prefix.length()));
            if (index < count) present[index] = true;
        }
        int missing = 0;
        for (boolean exists : present) if (!exists) missing++;
        if (missing == 0) return 0;
        // Native card may include output slots, research media, and progress art. Keep it
        // unchanged and place the continuation directly under its original bottom edge.
        int originalHeight = template.getSizeHeight(), width = template.getSizeWidth();
        final int cell = 18, margin = 3, gap = 4;
        int columns = Math.max(1, (width - 2 * margin) / cell);
        int addedHeight = gap + ((missing + columns - 1) / columns) * cell;
        template.setDynamicSized(false);
        template.setSize(width, originalHeight + addedHeight);
        int j = 0;
        for (int index = 0; index < count; index++) {
            if (present[index]) continue;
            Widget slot = cap.createWidget();
            slot.setId(cap.slotName(IO.IN, index));
            slot.setSelfPosition(margin + (j % columns) * cell, originalHeight + gap + (j / columns) * cell);
            slot.setSize(cell, cell);
            slot.setBackground(GuiTextures.SLOT);
            slot.setClientSideWidget();
            cap.applyWidgetInfo(slot, index, true, IO.IN, holder, recipe.recipeType, recipe,
                    recipe.getInputContents(cap).get(index), storage);
            template.addWidget(slot);
            j++;
        }
        return addedHeight;
    }
}
