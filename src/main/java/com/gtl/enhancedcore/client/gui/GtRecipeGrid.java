package com.gtl.enhancedcore.client.gui;

import com.google.common.collect.HashBasedTable;
import com.google.common.collect.Table;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ui.GTRecipeTypeUI;
import com.gtl.enhancedcore.common.gui.GuiStyle;
import com.gtl.enhancedcore.common.recipe.WorldFragmentRecipes;
import com.lowdragmc.lowdraglib.gui.texture.GuiTextureGroup;
import com.lowdragmc.lowdraglib.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.DoubleSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.apache.commons.lang3.mutable.MutableInt;

/** A display-only grid for oversized default GT templates; every slot remains a native capability widget. */
public final class GtRecipeGrid extends WidgetGroup {
    public static final String ID = "enhancedcore.recipe.grid";
    private static final int CELL = 18, MARGIN = 4, HEADING = 14, SECTION_GAP = 5;
    private static final int OUTPUT_COLUMNS = 10, OUTPUT_PAGE_SIZE = 40;
    private static final int OFF_PAGE = -10000;
    private final GTRecipe recipe;
    private final GTRecipeTypeUI.RecipeHolder holder;
    private final List<Binding> bindings = new ArrayList<>();
    private final int columns;
    private final List<Widget> pagedOutputs = new ArrayList<>();
    private int outputY, outputPage;

    public record Binding(IO io, RecipeCapability<?> capability, int index, Content content, boolean perTick,
                          Widget widget, Object storage) {}

    public GtRecipeGrid(GTRecipe recipe, GTRecipeTypeUI typeUI, DoubleSupplier progress) {
        super(0, 0, 1, 1);
        this.recipe = recipe;
        boolean fragments = WorldFragmentRecipes.isFragmentType(recipe.recipeType);
        columns = fragments ? OUTPUT_COLUMNS : Math.max(4, Math.min(16, (Minecraft.getInstance().getWindow().getGuiScaledWidth() - 100) / CELL));
        setId(ID); setClientSideWidget();
        Table<IO, RecipeCapability<?>, Object> storages = HashBasedTable.create();
        holder = new GTRecipeTypeUI.RecipeHolder(progress, storages, recipe.data.copy(), recipe.conditions, false, false);
        if (fragments) {
            layoutFragmentPages(typeUI, storages);
            rebind();
            return;
        }
        int y = MARGIN;
        for (IO io : new IO[]{IO.IN, IO.OUT}) {
            var capabilities = new LinkedHashSet<RecipeCapability<?>>();
            capabilities.addAll((io == IO.IN ? recipe.inputs : recipe.outputs).keySet());
            capabilities.addAll((io == IO.IN ? recipe.tickInputs : recipe.tickOutputs).keySet());
            for (RecipeCapability<?> cap : capabilities.stream().sorted(RecipeCapability.COMPARATOR).toList()) {
                if (!cap.doRenderSlot || cap.getWidgetClass() == null) continue;
                List<Content> contents = combined(recipe, io, cap);
                if (contents.isEmpty()) continue;
                int count = contents.size();
                String key = "gtl_enhancedcore.gui.recipe_grid." + (io == IO.IN ? "inputs" : "outputs");
                var title = new LabelWidget(MARGIN, y, () -> Component.translatable(key, cap.getName(), count).getString().replace("%", "%%"))
                        .setTextColor(GuiStyle.DARK_SECONDARY).setDropShadow(false);
                title.setClientSideWidget(); addWidget(title); y += HEADING;
                int rowY = y;
                bindSlots(io, cap, contents, typeUI, storages, (index, slot) ->
                        slot.setSelfPosition(MARGIN + index % columns * CELL, rowY + index / columns * CELL));
                y += (count + columns - 1) / columns * CELL + SECTION_GAP;
            }
        }
        setSize(Math.max(150, columns * CELL + MARGIN * 2), Math.max(8, y - SECTION_GAP + MARGIN));
        rebind();
    }

    private void layoutFragmentPages(GTRecipeTypeUI typeUI, Table<IO, RecipeCapability<?>, Object> storages) {
        int width = OUTPUT_COLUMNS * CELL + MARGIN * 2;
        var inputTitle = new LabelWidget(MARGIN, MARGIN + 4, Component.translatable("gtl_enhancedcore.gui.fragment_recipe.input"))
                .setTextColor(GuiStyle.LIGHT_TEXT).setDropShadow(false);
        inputTitle.setClientSideWidget();
        addWidget(inputTitle);
        var inputIndex = new MutableInt();
        for (var io : new IO[]{IO.IN, IO.OUT}) {
            var capabilities = new LinkedHashSet<RecipeCapability<?>>();
            capabilities.addAll((io == IO.IN ? recipe.inputs : recipe.outputs).keySet());
            capabilities.addAll((io == IO.IN ? recipe.tickInputs : recipe.tickOutputs).keySet());
            for (var cap : capabilities.stream().sorted(RecipeCapability.COMPARATOR).toList()) {
                if (!cap.doRenderSlot || cap.getWidgetClass() == null) continue;
                var contents = combined(recipe, io, cap);
                if (contents.isEmpty()) continue;
                bindSlots(io, cap, contents, typeUI, storages, (index, slot) -> {
                    if (io == IO.IN) {
                        int i = inputIndex.getAndIncrement();
                        slot.setSelfPosition(MARGIN + (i % 8 + 2) * CELL, MARGIN + i / 8 * CELL);
                    } else {
                        pagedOutputs.add(slot);
                    }
                });
            }
        }
        int headingY = MARGIN + Math.max(1, (inputIndex.intValue() + 7) / 8) * CELL + 1;
        outputY = headingY + HEADING;
        var title = new LabelWidget(MARGIN, headingY + 2,
                Component.translatable("gtl_enhancedcore.gui.fragment_recipe.outputs", pagedOutputs.size()))
                .setTextColor(GuiStyle.LIGHT_TEXT).setDropShadow(false);
        title.setClientSideWidget();
        addWidget(title);
        int pages = Math.max(1, (pagedOutputs.size() + OUTPUT_PAGE_SIZE - 1) / OUTPUT_PAGE_SIZE);
        if (pages > 1) {
            addPageButton("previous", width - 60, headingY - 1, -1, pages, GuiTextures.BUTTON_LEFT);
            addPageButton("next", width - 18, headingY - 1, 1, pages, GuiTextures.BUTTON_RIGHT);
            var number = new LabelWidget(width - 43, headingY + 2, () -> (outputPage + 1) + "/" + pages)
                    .setTextColor(GuiStyle.LIGHT_TEXT).setDropShadow(false);
            number.setClientSideWidget();
            addWidget(number);
        }
        setSize(width, outputY + OUTPUT_PAGE_SIZE / OUTPUT_COLUMNS * CELL);
        positionOutputs();
    }

    private void addPageButton(String name, int x, int y, int step, int pages, IGuiTexture texture) {
        var button = new ButtonWidget(x, y, 14, 14, texture, click -> {
            outputPage = Math.floorMod(outputPage + step, pages);
            positionOutputs();
        });
        button.setId(ID + "." + name);
        button.setHoverTooltips(Component.translatable("gtl_enhancedcore.gui.fragment_recipe." + name));
        button.setClientSideWidget();
        addWidget(button);
    }

    private void bindSlots(IO io, RecipeCapability<?> cap, List<Content> contents, GTRecipeTypeUI typeUI,
            Table<IO, RecipeCapability<?>, Object> storages, BiConsumer<Integer, Widget> position) {
        Object storage = cap.createXEIContainer(cap.createXEIContainerContents(contents, recipe, io));
        if (storage != null) storages.put(io, cap, storage);
        int nonTickCount = (io == IO.IN ? recipe.getInputContents(cap) : recipe.getOutputContents(cap)).size();
        for (int index = 0; index < contents.size(); index++) {
            Widget slot = cap.createWidget();
            position.accept(index, slot);
            slot.setId(cap.slotName(io, index));
            IGuiTexture base = cap == FluidRecipeCapability.CAP ? GuiTextures.FLUID_SLOT : GuiTextures.SLOT;
            byte overlayKey = (byte)((io == IO.OUT ? 2 : 0) + (cap == FluidRecipeCapability.CAP ? 1 : 0)
                    + (index == (io == IO.IN ? recipe.recipeType.getMaxInputs(cap) : recipe.recipeType.getMaxOutputs(cap)) - 1 ? 4 : 0));
            IGuiTexture overlay = typeUI.getSlotOverlays().get(overlayKey);
            slot.setBackground(overlay == null ? base : new GuiTextureGroup(base, overlay));
            bindings.add(new Binding(io, cap, index, contents.get(index), index >= nonTickCount, slot, storage));
            addWidget(slot);
        }
    }

    private int outputX(int index) { return MARGIN + index % OUTPUT_COLUMNS * CELL; }
    private int outputY(int index) { return outputY + index / OUTPUT_COLUMNS * CELL; }

    public List<Widget> pagedOutputs() { return List.copyOf(pagedOutputs); }
    public int outputPage() { return outputPage; }

    /** Keep hidden slots registered for JEI search, but move both drawing and hover away from the card. */
    private void positionOutputs() {
        for (int index = 0; index < pagedOutputs.size(); index++) {
            var widget = pagedOutputs.get(index);
            int cell = index - outputPage * OUTPUT_PAGE_SIZE;
            boolean visible = cell >= 0 && cell < OUTPUT_PAGE_SIZE;
            widget.setVisible(visible);
            widget.setSelfPosition(visible ? outputX(cell) : OFF_PAGE, visible ? outputY(cell) : OFF_PAGE);
        }
    }

    public int columns() { return columns; }
    public List<Binding> bindings() { return List.copyOf(bindings); }

    /** Native addSlots runs after template construction and can replace tooltips with its overwritten tick table. */
    public void rebind() {
        for (Binding binding : bindings) {
            binding.capability.applyWidgetInfo(binding.widget, binding.index, true, binding.io, holder,
                    recipe.recipeType, recipe, binding.content, binding.storage);
            binding.widget.setOverlay(binding.content.createOverlay(binding.perTick));
        }
    }

    public static boolean hasOverflow(GTRecipe recipe) {
        return hasOverflow(recipe, IO.IN) || hasOverflow(recipe, IO.OUT);
    }

    private static boolean hasOverflow(GTRecipe recipe, IO io) {
        var regular = io == IO.IN ? recipe.inputs : recipe.outputs;
        var tick = io == IO.IN ? recipe.tickInputs : recipe.tickOutputs;
        for (var cap : regular.keySet()) {
            if (exceedsSlotCount(recipe, io, cap, tick.getOrDefault(cap, List.of()).size())) return true;
        }
        for (var entry : tick.entrySet()) {
            if (!regular.containsKey(entry.getKey()) && exceedsSlotCount(recipe, io, entry.getKey(), entry.getValue().size())) return true;
        }
        return false;
    }

    private static boolean exceedsSlotCount(GTRecipe recipe, IO io, RecipeCapability<?> cap, int tickCount) {
        if (!cap.doRenderSlot || cap.getWidgetClass() == null) return false;
        int regularCount = (io == IO.IN ? recipe.getInputContents(cap) : recipe.getOutputContents(cap)).size();
        int declared = io == IO.IN ? recipe.recipeType.getMaxInputs(cap) : recipe.recipeType.getMaxOutputs(cap);
        return regularCount + tickCount > declared;
    }

    private static List<Content> combined(GTRecipe recipe, IO io, RecipeCapability<?> cap) {
        var result = new ArrayList<>(io == IO.IN ? recipe.getInputContents(cap) : recipe.getOutputContents(cap));
        result.addAll((io == IO.IN ? recipe.tickInputs : recipe.tickOutputs).getOrDefault(cap, List.of()));
        return result;
    }
}
