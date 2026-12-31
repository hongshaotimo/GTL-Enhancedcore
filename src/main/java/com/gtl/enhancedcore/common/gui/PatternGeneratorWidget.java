package com.gtl.enhancedcore.common.gui;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.PatternGeneratorNameSearch;
import com.gtl.enhancedcore.client.PatternGeneratorPresets;
import com.gtl.enhancedcore.common.item.*;
import com.gtl.enhancedcore.common.processreview.PatternLookup;
import com.gtl.enhancedcore.common.processreview.PatternQuery;
import com.lowdragmc.lowdraglib.gui.factory.HeldItemUIFactory;
import com.lowdragmc.lowdraglib.gui.texture.*;
import com.lowdragmc.lowdraglib.gui.widget.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Held-item menu with local navigation and server-authoritative recipes, filtering and generation. */
public final class PatternGeneratorWidget extends WidgetGroup {
    public static final int WIDTH = 310, HEIGHT = 240;
    private static final String PREFIX = "gtl_enhancedcore.gui.pattern_generator.";
    private static final int STATE = 100, TYPE = 101, CIRCUIT = 102, WHITE = 103, CLEAR = 104,
            PAGE = 105, SELECT = 106, SELECT_ALL = 107, GENERATE = 108, CANCEL = 109, FILL = 110,
            COLUMNS = 111, INCLUDE_TAG = 112, EXPORT_PRESET = 113, APPLY_PRESET = 114, INSPECT_PRESET = 115,
            ONLY_MISSING = 116, SWITCH_GRID = 117, RECHECK_GRID = 118, WATCH_GRID = 119, PRESET_FILE = 120, PRESET_PREVIEW = 121;
    private static final int BATCH_PER_TICK = 8;
    private final HeldItemUIFactory.HeldItemHolder holder;
    private final PatternGeneratorSettings settings;
    private final PatternGeneratorReview review = new PatternGeneratorReview();
    private final WidgetGroup network = new WidgetGroup(0, 0, WIDTH, HEIGHT);
    private final ButtonWidget networkSummary;
    private final ImageWidget defaultPreview,queuedType;
    private int skipped;
    private final WidgetGroup main = new WidgetGroup(0, 0, WIDTH, 158);
    private final WidgetGroup filters = new WidgetGroup(0, 0, WIDTH, HEIGHT);
    private final int[] selectedFilterSlots = new int[4];
    private final WidgetGroup circuits = new WidgetGroup(0, 0, WIDTH, 158);
    private final WidgetGroup previews = new WidgetGroup(0, 0, WIDTH, HEIGHT);
    private final WidgetGroup presets = new WidgetGroup(0, 0, WIDTH, HEIGHT);
    private final WidgetGroup savePreset = new WidgetGroup(0, 0, WIDTH, 158);
    private final WidgetGroup inventory = new WidgetGroup(0, 0, WIDTH, HEIGHT);
    private final List<FooterButton> bottomActions = new ArrayList<>(6);
    private final DraggableScrollableWidgetGroup grid = new ScrollViewport(10, 64, 290, 128)
            .setYScrollBarWidth(4).setYBarStyle(new ColorRectTexture(0xff9495a3), GuiTextures.VANILLA_BUTTON)
            .setUseScissor(true).setDraggable(false);
    private final DraggableScrollableWidgetGroup presetList = new ScrollViewport(10, 62, 126, 142)
            .setYScrollBarWidth(4).setYBarStyle(new ColorRectTexture(0xff9495a3), GuiTextures.VANILLA_BUTTON)
            .setUseScissor(true).setDraggable(false);
    private final DraggableScrollableWidgetGroup presetGrid = new ScrollViewport(146, 134, 154, 52)
            .setYScrollBarWidth(4).setYBarStyle(new ColorRectTexture(0xff9495a3), GuiTextures.VANILLA_BUTTON)
            .setUseScissor(true).setDraggable(false);
    private final Map<String, Integer> typeCounts = new HashMap<>();
    private List<GTRecipeType> types = List.of();
    private List<PatternGeneratorRecipes.Entry> all = List.of(), matching = List.of();
    private final Set<String> unchecked = new HashSet<>();
    private Set<String> restoredSelection;
    private List<Preview> previewPage = List.of();
    private int revision, page, count, selected, pendingCount, generated, failed, availablePatterns;
    private int queuedTransfers;
    private long lastAvailableCheck = -1;
    private boolean running, ready, whiteDirty, saveRequested, watchingNetwork;
    private long editAt;
    private String inputDraft = "", outputDraft = "", presetName = "", presetMessage = "";
    private Component feedback = Component.empty();
    private final SelectorWidget typeSelector;
    private final ButtonWidget generationButton, cancelButton, selectAllButton, previousButton, nextButton, fillButton, mainFillButton;
    private final ButtonWidget previewButton, applyPresetButton, savePresetButton;
    private final PatternGeneratorGhostWidget machineSlot;
    private final List<Widget> configuration = new ArrayList<>();
    private PatternGeneratorPresetFiles.Preset chosenPreset;
    private String inspectedMachine = "", inspectedMode = "";
    private int inspectedAvailable, inspectedMissing, presetRequest;

    // WidgetGroup's default union of child hitboxes includes the offscreen portion of
    // partially clipped rows. Keep scroll, clicks, tooltips and JEI inside the actual scissor.
    private static final class ScrollViewport extends DraggableScrollableWidgetGroup {
        ScrollViewport(int x, int y, int width, int height) {
            super(x, y, width, height);
        }

        @Override public boolean isMouseOverElement(double mouseX, double mouseY) {
            var pos = getPosition();
            var size = getSize();
            return Widget.isMouseOver(pos.x, pos.y, size.width, size.height, mouseX, mouseY);
        }

        @Override public Widget getHoverElement(double mouseX, double mouseY) {
            return isMouseOverElement(mouseX, mouseY) ? super.getHoverElement(mouseX, mouseY) : null;
        }
    }

    private record Preview(String id, int circuit, long eut, String tier,
                           List<GenericStack> inputs, List<GenericStack> outputs, boolean checked) {}

    public PatternGeneratorWidget(HeldItemUIFactory.HeldItemHolder holder) {
        super(0, 0, WIDTH, HEIGHT);
        setId("pattern_generator");
        this.holder = holder;
        settings = PatternGeneratorSettings.load(holder.getHeld());
        queuedTransfers = settings.transferRecipes.size();
        inputDraft = settings.inputWhite; outputDraft = settings.outputWhite;
        ready = inputDraft.isBlank() && outputDraft.isBlank();
        refreshMachine();
        if (holder.getPlayer() instanceof ServerPlayer) rebuild(false);

        addWidget(text(10, 5, 290, 12, () -> tr("title")));
        addWidget(new ImageWidget(10, 19, 290, 1, new ColorRectTexture(0xff8b8c99)).setClientSideWidget());
        main.addWidget(panel(10, 22, 290, 36));
        main.addWidget(label(16, 26, "step_machine"));
        machineSlot = new PatternGeneratorGhostWidget(16, 36,
                () -> settings.machine.isEmpty() ? null : new GenericStack(AEItemKey.of(settings.machine), 1),
                stack -> stack.what() instanceof AEItemKey item && item.getItem() instanceof MetaMachineItem,
                this::setMachine, PREFIX + "machine_hint");
        machineSlot.setId("pattern_generator.machine");
        main.addWidget(machineSlot);
        main.addWidget(text(42, 35, 248, 10, () -> settings.machine.isEmpty() ? tr("machine_empty") : settings.machine.getHoverName().getString()));
        main.addWidget(text(42, 46, 248, 9, () -> settings.onlyMissing && hasQueue()
                ? settings.queueNetwork==review.ticket() ? review.label().getString() : tr("network_wait")
                : tr("drag_hint")));
        main.addWidget(label(10, 60, "step_recipe"));
        main.addWidget(label(214, 60, "circuit"));
        typeSelector = new SelectorWidget(10, 71, 194, 18, List.of(), 6)
                .setButtonBackground(GuiTextures.VANILLA_BUTTON).setBackground(GuiTextures.BACKGROUND)
                .setFontColor(0xff303030).setCandidatesSupplier(this::typeLabels)
                .setSupplier(this::selectedTypeLabel).setOnChanged(value -> {
                    if (!holder.isRemote()) return;
                    int index = typeLabels().indexOf(value);
                    if (index >= 0 && index < types.size()) send(TYPE, buffer -> buffer.writeUtf(types.get(index).registryName.toString(), 256));
                });
        typeSelector.setClientSideWidget(); typeSelector.setId("pattern_generator.type");
        configuration.add(typeSelector);
        queuedType=center(10,71,194,18,this::selectedTypeLabel);
        queuedType.setBackground(GuiTextures.BACKGROUND, queuedType.getImage());
        queuedType.setVisible(false);
        main.addWidget(queuedType);
        var circuitButton = button(214, 71, 86, 18, this::circuitLabel, () -> show(circuits));
        circuitButton.setId("pattern_generator.circuit"); configuration.add(circuitButton); main.addWidget(circuitButton);
        var filterButton = button(10, 92, 140, 18, () -> settings.onlyMissing ? tr("filters_network",settings.filterCount())
                : settings.filterCount() == 0 ? tr("filters_optional") : tr("filters_active", settings.filterCount()), () -> show(filters));
        filterButton.setId("pattern_generator.filters"); main.addWidget(filterButton);
        previewButton = button(160, 92, 140, 18,
                () -> hasQueue() ? tr("open_queue", pendingCount + queuedTransfers) : tr("open_preview", count),
                () -> { flushWhite(); show(previews); });
        previewButton.setId("pattern_generator.open_preview"); main.addWidget(previewButton);
        main.addWidget(button(10, 115, 140, 18, () -> tr("presets"), this::openPresets).setId("pattern_generator.presets"));
        main.addWidget(button(160, 115, 140, 18, () -> tr("save_preset"), () -> { flushWhite(); presetMessage = ""; show(savePreset); }).setId("pattern_generator.save_preset"));
        mainFillButton = button(10, 138, 290, 18, this::fillLabel, this::requestFill);
        mainFillButton.setId("pattern_generator.fill"); mainFillButton.setHoverTooltips(List.of(Component.translatable(PREFIX + "fill_hint")));
        main.addWidget(mainFillButton);
        // LDLib dispatches input in reverse child order; popups must precede covered controls.
        main.addWidget(typeSelector);

        previews.addWidget(button(10, 24, 60, 18, () -> tr("back_main"), () -> show(main)));
        defaultPreview=text(76, 24, 132, 18, () -> tr("step_preview"));
        previews.addWidget(defaultPreview);
        networkSummary=button(74,24,134,18,()->tr("network_preview",review.stateLabel().getString()),()->show(network));
        networkSummary.setId("pattern_generator.network_summary");
        previews.addWidget(networkSummary);
        var columns = selector(214, 24, 86, () -> java.util.stream.IntStream.rangeClosed(1, 10).mapToObj(i -> tr("column_count", i)).toList(),
                () -> tr("column_count", settings.previewColumns), value -> {
                    for (int i = 1; i <= 10; i++) if (value.equals(tr("column_count", i))) { int n = i; send(COLUMNS, b -> b.writeVarInt(n)); break; }
                });
        columns.setHoverTooltips(List.of(Component.translatable(PREFIX + "columns_hint")));
        columns.setId("pattern_generator.columns");
        previousButton = button(10, 45, 18, 16, () -> "<", () -> page(-1));
        nextButton = button(100, 45, 18, 16, () -> ">", () -> page(1));
        previews.addWidget(center(30, 45, 68, 16, () -> count == 0 ? "0 / 0" : (page + 1) + " / " + PatternGeneratorLayout.pages(count, settings.previewColumns)));
        selectAllButton = button(128, 45, 80, 16, () -> tr(selected == count && count > 0 ? "unselect_all" : "select_all"),
                () -> send(SELECT_ALL, b -> { b.writeVarInt(revision); b.writeBoolean(selected != count); }));
        previews.addWidget(text(216, 45, 84, 16, () -> tr("page_capacity", PatternGeneratorLayout.capacity(settings.previewColumns))));
        grid.setClientSideWidget(); grid.setBackground(GuiTextures.BACKGROUND_INVERSE); previews.addWidget(grid);
        previews.addWidget(text(10, 196, 290, 14, () -> {
            if (!feedback.getString().isEmpty()) return feedback.getString();
            return settings.onlyMissing && !hasQueue() ? review.summary() : tr("selected_total", selected, count);
        }));
        cancelButton = button(240, 196, 60, 14, () -> tr("cancel_pending"), () -> send(CANCEL, b -> {}));
        cancelButton.setId("pattern_generator.cancel_pending"); previews.addWidget(cancelButton);
        generationButton = footerButton(10, 140, this::generationLabel, this::compactGenerationLabel,
                () -> { if (!flushWhite()) send(GENERATE, b -> b.writeVarInt(revision)); });
        generationButton.setId("pattern_generator.generate"); previews.addWidget(generationButton);
        fillButton = footerButton(160, 140, this::fillLabel,
                () -> tr(queuedTransfers > 0 ? "fill_resume_compact" : "fill_compact", fillCount()), this::requestFill);
        fillButton.setHoverTooltips(List.of(Component.translatable(PREFIX + "fill_hint"))); previews.addWidget(fillButton);
        previews.addWidget(columns);
        // Keep navigation above the scroll viewport in LDLib's reverse-order input dispatch.
        previews.addWidget(previousButton);
        previews.addWidget(nextButton);
        previews.addWidget(selectAllButton);

        buildFilters(); buildCircuits(); buildNetwork();
        presets.addWidget(button(10, 24, 60, 18, () -> tr("back_main"), () -> show(main)));
        presets.addWidget(text(76, 24, 132, 18, () -> tr("presets")));
        presets.addWidget(button(214, 24, 86, 18, () -> tr("open_folder"), this::openPresetDirectory));
        presets.addWidget(text(10, 46, 290, 12, () -> tr("preset_share_hint")));
        presetList.setClientSideWidget(); presets.addWidget(presetList);
        presets.addWidget(text(146, 64, 154, 12, () -> chosenPreset == null ? tr("preset_choose") : chosenPreset.name()));
        presets.addWidget(text(146, 79, 154, 11, () -> chosenPreset == null ? "" : tr("preset_author", chosenPreset.author())));
        presets.addWidget(text(146, 93, 154, 11, () -> inspectedMachine));
        presets.addWidget(text(146, 107, 154, 11, () -> inspectedMode));
        presets.addWidget(text(146, 121, 154, 11, () -> chosenPreset == null ? "" : tr("preset_available", inspectedAvailable, inspectedMissing)));
        presetGrid.setClientSideWidget(); presets.addWidget(presetGrid);
        presets.addWidget(text(146, 190, 154, 15, () -> presetMessage));
        presets.addWidget(footerButton(10, 126, () -> tr("refresh_presets"), null, this::openPresets));
        applyPresetButton = footerButton(146, 154, () -> tr("apply_preview"), null, () -> submitPreset(APPLY_PRESET));
        applyPresetButton.setId("pattern_generator.apply_preset"); presets.addWidget(applyPresetButton);

        savePreset.addWidget(label(10, 28, "save_preset"));
        savePreset.addWidget(button(214, 24, 86, 18, () -> tr("back_main"), () -> show(main)));
        savePreset.addWidget(label(10, 48, "preset_name"));
        var nameField = new TextFieldWidget(10, 62, 290, 18, () -> presetName, value -> presetName = value)
                .setMaxStringLength(48).setTextColor(0xffeeeeee).setBackground(GuiTextures.DISPLAY);
        nameField.setClientSideWidget(); savePreset.addWidget(nameField);
        savePreset.addWidget(text(10, 87, 290, 14, () -> tr("preset_save_hint")));
        savePreset.addWidget(text(10, 105, 290, 14, () -> tr("selected_total", selected, count)));
        savePreset.addWidget(text(10, 123, 290, 12, () -> presetMessage));
        savePresetButton = button(10, 140, 140, 16, () -> tr("save_local"), () -> {
            if (flushWhite()) return;
            saveRequested = true;
            send(EXPORT_PRESET, b -> { b.writeVarInt(revision); b.writeUtf(presetName.strip(), 48); });
        });
        savePresetButton.setId("pattern_generator.save_local"); savePreset.addWidget(savePresetButton);
        savePreset.addWidget(button(160, 140, 140, 16, () -> tr("open_folder"), this::openPresetDirectory));
        // Page popups can extend over inventory slots, so pages also need input priority.
        bindInventory(); addWidget(inventory);
        for (WidgetGroup view : List.of(main, filters, circuits, previews, presets, savePreset, network)) addWidget(view);
        show(main); updateQueueHelp(); updateControls();
    }

    private int fillCount() {
        return (settings.onlyMissing ? 0 : availablePatterns) + (queuedTransfers > 0 ? queuedTransfers : selected);
    }

    private String fillLabel() {
        return tr(queuedTransfers > 0 ? "fill_resume" : "fill_target", fillCount());
    }

    private void requestFill() {
        if (!flushWhite()) send(FILL, b -> b.writeVarInt(revision));
    }

    private void buildFilters() {
        var tagSelectors = new ArrayList<SelectorWidget>();
        filters.addWidget(label(10, 28, "filters_optional"));
        filters.addWidget(button(214, 24, 86, 18, () -> tr("back_main"), () -> { flushWhite(); show(main); }));
        for (int side = 0; side < 2; side++) {
            boolean input = side == 0;
            int x = input ? 10 : 160;
            filters.addWidget(label(x, 44, input ? "input_white" : "output_white"));
            var editor = new TextFieldWidget(x, 55, 140, 18, () -> input ? inputDraft : outputDraft, value -> {
                if (input) inputDraft = PatternGeneratorSettings.limit(value); else outputDraft = PatternGeneratorSettings.limit(value);
                whiteDirty = true; editAt = System.currentTimeMillis();
            }).setMaxStringLength(256).setTextColor(0xffeeeeee).setBackground(GuiTextures.DISPLAY);
            editor.setClientSideWidget(); editor.setId("pattern_generator." + (input ? "input_white" : "output_white"));
            editor.setHoverTooltips(List.of(Component.translatable(PREFIX + "white_hint")));
            configuration.add(editor); filters.addWidget(editor);
            filters.addWidget(label(x, 123, input ? "input_black" : "output_black"));
            for (int mode = 0; mode < 2; mode++) {
                boolean exclude = mode == 1;
                int group = side * 2 + mode;
                int y = exclude ? 136 : 78;
                String groupId = (input ? "input_" : "output_") + (exclude ? "black" : "include");
                for (int index = 0; index < PatternGeneratorSettings.FILTER_SLOTS; index++) {
                    int slot = index;
                    var ghost = new PatternGeneratorGhostWidget(x + 1 + index * 20, y,
                            () -> settings.filterSlots(input, exclude)[slot], stack -> true,
                            stack -> setFilter(input, exclude, slot, stack), PREFIX + "multi_filter_hint")
                            .selection(() -> selectedFilterSlots[group] = slot, () -> selectedFilterSlots[group] == slot,
                                    () -> Component.literal(filterLabel(input, exclude, slot)));
                    ghost.setId("pattern_generator." + groupId + "." + slot);
                    configuration.add(ghost); filters.addWidget(ghost);
                }
                var tags = selector(x, y + 21, 140,
                        () -> filterLabels(input, exclude, selectedFilterSlots[group]),
                        () -> filterLabel(input, exclude, selectedFilterSlots[group]), value -> {
                            int slot = selectedFilterSlots[group];
                            int index = filterLabels(input, exclude, slot).indexOf(value);
                            if (index < 0) return;
                            List<String> names = PatternGeneratorSettings.tags(settings.filterSlots(input, exclude)[slot]);
                            if (index > names.size()) return;
                            String tag = index == 0 ? "" : names.get(index - 1);
                            send(INCLUDE_TAG, b -> { b.writeBoolean(input); b.writeBoolean(exclude); b.writeVarInt(slot); b.writeUtf(tag, 256); });
                        });
                tags.setMaxCount(3);
                tags.setId("pattern_generator." + groupId + "_tag");
                tags.setHoverTooltips(List.of(Component.translatable(PREFIX + "multi_tag_hint")));
                configuration.add(tags); tagSelectors.add(tags);
            }
        }
        filters.addWidget(center(10, 181, 290, 12, () -> tr("multi_filter_rule")));
        var missing=button(10,194,140,16,()->tr(settings.onlyMissing?"only_on":"only_off"),
                ()->send(ONLY_MISSING,b->b.writeVarInt(revision)));
        missing.setId("pattern_generator.only_missing");
        missing.setHoverTooltips(List.of(Component.translatable(PREFIX+"only_help")));
        filters.addWidget(missing);configuration.add(missing);
        var choose=button(160,194,140,16,()->tr("network_preview",settings.onlyMissing?review.stateLabel().getString():tr("network_choose")),
                ()->show(network));
        choose.setId("pattern_generator.network"); filters.addWidget(choose);
        var clear = footerButton(10, 140, () -> tr("clear_filters"), null, this::clearFilters);
        configuration.add(clear); filters.addWidget(clear);
        filters.addWidget(footerButton(160, 140, () -> tr("view_matches", count), () -> tr("view_matches_compact", count),
                () -> { flushWhite(); show(previews); }));
        // Popups are last so covered slots and buttons cannot steal their input.
        for (var tags : tagSelectors) filters.addWidget(tags);
    }

    private void buildNetwork() {
        network.addWidget(label(10,28,"network_title"));
        network.addWidget(button(214,24,86,18,()->tr("back_main"),()->show(main)));
        var details=new ImageWidget(10,46,290,114,GuiTextures.BACKGROUND);
        details.setClientSideWidget(); network.addWidget(details);
        network.addWidget(text(16,50,278,14,()->review.label().getString()));
        network.addWidget(text(16,68,278,13,()->review.stateLabel().getString()));
        network.addWidget(text(16,86,278,13,()->settings.onlyMissing ? review.summary() : tr("only_off")));
        network.addWidget(text(16,104,278,13,()->settings.onlyMissing ? review.excluded() : ""));
        network.addWidget(text(16,124,278,13,()->tr("network_bind")));
        network.addWidget(text(16,141,278,13,()->tr("network_pause")));
        var cycle=button(10,166,140,18,()->tr("network_next"),()->send(SWITCH_GRID,b->b.writeVarInt(revision)));
        cycle.setId("pattern_generator.switch");network.addWidget(cycle);
        var check=button(160,166,140,18,()->tr(hasQueue()?"network_resume":"network_refresh"),
                ()->send(RECHECK_GRID,b->b.writeVarInt(revision)));
        check.setId("pattern_generator.recheck");network.addWidget(check);
        network.addWidget(text(10,189,290,18,()->feedback.getString()));
        network.addWidget(footerButton(10,140,()->tr("filters_optional"),null,()->show(filters)));
        network.addWidget(footerButton(160,140,()->tr("view_matches",count),null,()->{ flushWhite();show(previews); }));
    }

    private List<String> filterLabels(boolean input, boolean exclude, int slot) {
        var result = new ArrayList<String>(); result.add(tr("include_exact"));
        PatternGeneratorSettings.tags(settings.filterSlots(input, exclude)[slot]).forEach(tag -> result.add("#" + tag));
        return result;
    }

    private String filterLabel(boolean input, boolean exclude, int slot) {
        if (settings.filterSlots(input, exclude)[slot] == null) return tr("filter_slot_empty", slot + 1);
        String tag = settings.filterTags(input, exclude)[slot];
        return tr("filter_slot_label", slot + 1, tag.isEmpty() ? tr("include_exact") : "#" + tag);
    }

    private void buildCircuits() {
        circuits.addWidget(label(10, 28, "choose_circuit"));
        circuits.addWidget(button(214, 24, 86, 18, () -> tr("back_main"), () -> show(main)));
        circuits.addWidget(button(10, 46, 110, 18, () -> tr("circuit_any"), () -> circuit(PatternGeneratorFilter.ANY_CIRCUIT)));
        circuits.addWidget(button(125, 46, 110, 18, () -> tr("circuit_none"), () -> circuit(PatternGeneratorFilter.NO_CIRCUIT)));
        circuits.addWidget(button(240, 46, 60, 18, () -> settings.circuit==0?"[0]":"0", () -> circuit(0)));
        for (int value = 1; value <= 32; value++) {
            int chosen = value;
            var choice = button(10 + ((value - 1) % 8) * 37, 70 + ((value - 1) / 8) * 19, 31, 18,
                    () -> (settings.circuit == chosen ? "[" : "") + chosen + (settings.circuit == chosen ? "]" : ""), () -> circuit(chosen));
            configuration.add(choice); circuits.addWidget(choice);
        }
        circuits.addWidget(center(10, 148, 290, 10, () -> tr("circuit_hint")));
    }

    private void bindInventory() {
        int startX = (WIDTH - 162) / 2;
        for (int row = 0; row < 3; row++) for (int column = 0; column < 9; column++)
            inventory.addWidget(new SlotWidget(holder.getPlayer().getInventory(), 9 + row * 9 + column,
                    startX + column * 18, 160 + row * 18).setBackgroundTexture(GuiTextures.SLOT));
        for (int column = 0; column < 9; column++) inventory.addWidget(new SlotWidget(holder.getPlayer().getInventory(), column,
                startX + column * 18, 218).setBackgroundTexture(GuiTextures.SLOT));
    }

    private static LabelWidget label(int x, int y, String key) {
        var label = new LabelWidget(x, y, PREFIX + key).setTextColor(0xff303030).setDropShadow(false);
        label.setClientSideWidget(); return label;
    }
    private static ImageWidget text(int x, int y, int width, int height, Supplier<String> supplier) {
        var image = new ImageWidget(x, y, width, height, new TextTexture(() -> supplier.get().replace("%", "%%")).setWidth(width)
                .setType(TextTexture.TextType.LEFT_HIDE).setColor(0xff303030).setDropShadow(false));
        image.setClientSideWidget(); return image;
    }
    private static ImageWidget center(int x, int y, int width, int height, Supplier<String> supplier) {
        var image = new ImageWidget(x, y, width, height, new TextTexture(() -> supplier.get().replace("%", "%%")).setWidth(width)
                .setType(TextTexture.TextType.HIDE).setColor(0xff303030).setDropShadow(false));
        image.setClientSideWidget(); return image;
    }
    private static ImageWidget panel(int x, int y, int width, int height) {
        var image = new ImageWidget(x, y, width, height, GuiTextures.BACKGROUND); image.setClientSideWidget(); return image;
    }
    private ButtonWidget button(int x, int y, int width, int height, Supplier<String> title, Runnable clicked) {
        var button = new ButtonWidget(x, y, width, height, new GuiTextureGroup(GuiTextures.VANILLA_BUTTON,
                new TextTexture(() -> title.get().replace("%", "%%")).setWidth(width - 6).setType(TextTexture.TextType.HIDE).setColor(0xff303030).setDropShadow(false)),
                click -> { if (click.isRemote) clicked.run(); });
        button.setClientSideWidget(); return button;
    }
    private FooterButton footerButton(int x, int width, Supplier<String> title, Supplier<String> compact, Runnable clicked) {
        var button = new FooterButton(x, width, title, compact, clicked);
        bottomActions.add(button);
        return button;
    }

    @Override public void onScreenSizeUpdate(int width, int height) {
        super.onScreenSizeUpdate(width, height);
        if (gui == null || !holder.isRemote()) return;
        for (var action : bottomActions)
            action.fit(getPositionX(), getPositionY(), width, height);
    }

    /** Only the bottom six actions need to leave room for the screen-corner overlay buttons. */
    private static final class FooterButton extends ButtonWidget {
        private final int originalX, originalWidth;
        private final Supplier<String> title, compactTitle;
        private final TextTexture caption;

        FooterButton(int x, int width, Supplier<String> title, Supplier<String> compactTitle, Runnable clicked) {
            super(x, PatternGeneratorLayout.FOOTER_Y, width, PatternGeneratorLayout.FOOTER_HEIGHT,
                    click -> { if (click.isRemote) clicked.run(); });
            this.originalX = x;
            this.originalWidth = width;
            this.title = title;
            this.compactTitle = compactTitle;
            caption = new TextTexture(() -> captionText().replace("%", "%%")).setWidth(width - 6)
                    .setType(TextTexture.TextType.HIDE).setColor(0xff303030).setDropShadow(false);
            setBackground(new GuiTextureGroup(GuiTextures.VANILLA_BUTTON, caption));
            setClientSideWidget();
        }

        private void fit(int left, int top, int width, int height) {
            var bounds = PatternGeneratorLayout.footer(originalX, originalWidth, left, top, width, height);
            setSelfPositionX(bounds.x());
            if (getSizeWidth() != bounds.width()) {
                setSizeWidth(bounds.width());
                caption.setWidth(bounds.width() - 6);
                caption.updateText(captionText().replace("%", "%%"));
            }
        }

        private boolean needsShortLabel(String full) {
            return getSizeWidth() < originalWidth && Client.textWidth(full) > getSizeWidth() - 6;
        }

        private String captionText() {
            String full = title.get();
            return compactTitle != null && needsShortLabel(full) ? compactTitle.get() : full;
        }

        @Override protected void drawTooltipTexts(int x, int y) {
            if (getSizeWidth() < originalWidth && isMouseOverElement(x, y)
                    && gui != null && gui.getModularUIGui() != null && gui.mainGroup.getHoverElement(x, y) == this) {
                String full = title.get();
                if (needsShortLabel(full)) {
                    var lines = new ArrayList<Component>(tooltipTexts.size() + 1);
                    lines.add(Component.literal(full));
                    lines.addAll(tooltipTexts);
                    gui.getModularUIGui().setHoverTooltip(lines, ItemStack.EMPTY, null, null);
                    return;
                }
            }
            super.drawTooltipTexts(x, y);
        }

        private static final class Client {
            static int textWidth(String text) {
                return net.minecraft.client.Minecraft.getInstance().font.width(text);
            }
        }
    }

    private SelectorWidget selector(int x, int y, int width, Supplier<List<String>> candidates, Supplier<String> current, Consumer<String> changed) {
        var selector = new SelectorWidget(x, y, width, 18, List.of(), 6).setButtonBackground(GuiTextures.VANILLA_BUTTON)
                .setBackground(GuiTextures.BACKGROUND).setFontColor(0xff303030).setCandidatesSupplier(candidates)
                .setSupplier(current).setOnChanged(value -> { if (holder.isRemote()) changed.accept(value); });
        selector.setClientSideWidget(); return selector;
    }
    private static String tr(String suffix, Object... arguments) { return Component.translatable(PREFIX + suffix, arguments).getString(); }
    private void show(WidgetGroup view) {
        if (holder.isRemote() && watchingNetwork!=(view==network)) {
            watchingNetwork=view==network;
            send(WATCH_GRID,b->b.writeBoolean(watchingNetwork));
        }
        for (WidgetGroup group : List.of(main, filters, circuits, previews, presets, savePreset,network)) group.setVisible(group == view);
        inventory.setVisible(view != previews && view != presets && view != filters && view!=network);
    }
    private List<String> typeLabels() {
        return types.stream().map(type -> Component.translatable(PatternGeneratorRecipes.typeTranslation(type)).getString()
                + " (" + typeCounts.getOrDefault(type.registryName.toString(), 0) + ")").toList();
    }
    private String selectedTypeLabel() {
        for (int index = 0; index < types.size(); index++) if (types.get(index).registryName.toString().equals(settings.recipeType)) return typeLabels().get(index);
        return tr(settings.machine.isEmpty() ? "type_wait_machine" : "type_unavailable");
    }
    private String circuitLabel() { return settings.circuit == PatternGeneratorFilter.ANY_CIRCUIT ? tr("circuit_any") :
            settings.circuit == PatternGeneratorFilter.NO_CIRCUIT ? tr("circuit_none") : tr("circuit_value", settings.circuit); }
    private String compactGenerationLabel() {
        if (running) return tr("generating_compact", pendingCount);
        if (pendingCount > 0) return tr("resume_compact", pendingCount);
        if (!ready || whiteDirty) return tr("filtering_compact");
        return tr("generate_compact", selected);
    }

    private String generationLabel() {
        if (running) return tr("generating", generated, pendingCount);
        if (pendingCount > 0) return tr("resume", pendingCount);
        if (!ready || whiteDirty) return tr("filtering");
        return tr("generate_selected", selected);
    }

    private boolean hasQueue() {
        return pendingCount > 0 || queuedTransfers > 0;
    }

    // A removed machine or recipe type must not strand a saved queue behind a disabled preview.
    private boolean orphanedQueue() {
        return hasQueue() && types.isEmpty();
    }

    private void updateQueueHelp() {
        previewButton.setHoverTooltips(List.of(Component.translatable(PREFIX + (orphanedQueue() ? "recipes_changed" : "main_hint"))));
        generationButton.setHoverTooltips(List.of(Component.translatable(PREFIX + "generate_hint")));
    }

    private void updateControls() {
        boolean editable = !hasQueue();
        defaultPreview.setVisible(!settings.onlyMissing);
        networkSummary.setVisible(settings.onlyMissing);
        if (settings.onlyMissing) networkSummary.setHoverTooltips(List.of(review.label(),Component.literal(review.summary()),
                Component.literal(review.excluded()),Component.translatable(PREFIX+"selected_total",selected,count)));
        boolean verified=!settings.onlyMissing || review.ready() && (editable || settings.queueNetwork==review.ticket());
        machineSlot.setActive(editable);
        for (Widget widget : configuration) widget.setActive(editable);
        typeSelector.setVisible(editable); queuedType.setVisible(!editable);
        typeSelector.setActive(editable && !types.isEmpty());
        generationButton.setActive(verified && !types.isEmpty() && !running && queuedTransfers == 0 && ready && !whiteDirty && (selected > 0 || pendingCount > 0));
        selectAllButton.setActive(editable && ready && count > 0);
        previousButton.setActive(ready && page > 0);
        nextButton.setActive(ready && page + 1 < PatternGeneratorLayout.pages(count, settings.previewColumns));
        cancelButton.setVisible(!editable); cancelButton.setActive(!editable);
        boolean canFill = verified && !orphanedQueue() && !running && pendingCount == 0 && ready && !whiteDirty && fillCount()>0;
        fillButton.setActive(canFill); mainFillButton.setActive(canFill);
        previewButton.setActive(!types.isEmpty() || !editable);
        applyPresetButton.setActive(editable && chosenPreset != null && inspectedAvailable > 0);
        savePresetButton.setActive(editable && ready && !whiteDirty && !presetName.isBlank() && selected > 0 && !saveRequested);
    }

    private List<Component> previewDetails(Preview value) {
        var lines = new ArrayList<Component>();
        lines.add(Component.translatable(PREFIX + "preview_info", value.tier(), value.eut(), value.circuit() == PatternGeneratorFilter.NO_CIRCUIT ? tr("circuit_none") : tr("circuit_value", value.circuit())));
        lines.add(Component.translatable(PREFIX + "preview_inputs"));
        for (var stack : value.inputs()) lines.add(stack.what().getDisplayName().copy().append(" × " + stack.amount()));
        lines.add(Component.translatable(PREFIX + "preview_outputs"));
        for (var stack : value.outputs()) lines.add(stack.what().getDisplayName().copy().append(" × " + stack.amount()));
        lines.add(Component.literal(value.id()));
        return lines;
    }

    private void rebuildGrid() {
        int scroll = grid.getScrollYOffset();
        grid.clearAllWidgets();
        int cellWidth = 284 / settings.previewColumns;
        for (int i = 0; i < previewPage.size(); i++) {
            Preview value = previewPage.get(i);
            int x = 2 + PatternGeneratorLayout.column(i) * cellWidth;
            int y = 2 + PatternGeneratorLayout.row(i) * 18;
            var cell = recipeCell(value, x, y, cellWidth - 2, true);
            cell.setId("pattern_generator.recipe." + i); grid.addWidget(cell);
        }
        if (previewPage.isEmpty()) grid.addWidget(center(8, 40, 270, 34,
                () -> settings.onlyMissing && !review.ready() ? review.summary() :
                        tr(orphanedQueue() ? "type_unavailable" : !ready ? "filtering" : "no_matches")));
        int contentHeight = 1 + Math.min(PatternGeneratorLayout.ROWS, previewPage.size()) * 18;
        grid.setScrollYOffset(Math.min(scroll, Math.max(0, contentHeight - grid.getSize().height)));
    }

    private ButtonWidget recipeCell(Preview value, int x, int y, int width, boolean selectable) {
        ItemStack icon = value.outputs().isEmpty() ? ItemStack.EMPTY : PatternGeneratorGhostWidget.display(value.outputs().getFirst());
        // Draw the item at native 16px size instead of stretching it across a wide column.
        var cell = new RecipeCell(x, y, width, value, icon, selectable);
        cell.setHoverTooltips(previewDetails(value)); cell.setClientSideWidget(); return cell;
    }

    private final class RecipeCell extends ButtonWidget {
        private final Preview value;
        private final ItemStackTexture iconTexture;
        private final TextTexture nameTexture, checkTexture;
        private final boolean selectable;
        private RecipeCell(int x, int y, int width, Preview value, ItemStack icon, boolean selectable) {
            super(x, y, width, 17, new GuiTextureGroup(new ColorRectTexture(value.checked() && selectable ? 0xffb7c7b7 : 0xffd3d3dc),
                    new ColorBorderTexture(1, value.checked() && selectable ? 0xff477447 : 0xff9696a5)), click -> {});
            this.value = value; this.selectable = selectable;
            iconTexture = new ItemStackTexture(icon);
            nameTexture = new TextTexture((value.outputs().isEmpty() ? "" : value.outputs().getFirst().what().getDisplayName().getString()).replace("%", "%%"))
                    .setWidth(Math.max(1, width - 30)).setType(TextTexture.TextType.LEFT_HIDE).setColor(0xff303030).setDropShadow(false);
            checkTexture = new TextTexture("✓").setColor(0xff265226).setDropShadow(false);
            setOnPressCallback(click -> { if (click.isRemote && selectable && !hasQueue() && ready)
                send(SELECT, b -> { b.writeVarInt(revision); b.writeUtf(value.id(), 256); }); });
        }
        @Override public boolean isMouseOverElement(double mouseX, double mouseY) {
            return super.isMouseOverElement(mouseX, mouseY)
                    && getParent() instanceof ScrollViewport viewport && viewport.isMouseOverElement(mouseX, mouseY);
        }
        @Override public void drawInBackground(net.minecraft.client.gui.GuiGraphics graphics, int mx, int my, float partial) {
            super.drawInBackground(graphics, mx, my, partial);
            iconTexture.draw(graphics, mx, my, getPosition().x + 1, getPosition().y, 16, 16);
            if (getSize().width >= 64 && !value.outputs().isEmpty())
                nameTexture.draw(graphics, mx, my, getPosition().x + 19, getPosition().y, getSize().width - 30, 17);
            if (selectable && value.checked())
                checkTexture.draw(graphics, mx, my, getPosition().x + getSize().width - 9, getPosition().y + 3, 8, 11);
        }
    }

    private void openPresets() {
        if (!holder.isRemote()) return;
        show(presets); presetRequest++; presetList.clearAllWidgets(); chosenPreset = null; inspectedAvailable = inspectedMissing = 0;
        inspectedMachine = inspectedMode = presetMessage = ""; presetGrid.clearAllWidgets();
        try {
            var listing = PatternGeneratorPresets.list();
            int index = 0;
            for (var preset : listing.presets()) {
                var row = button(0, index++ * 28, 118, 26, () -> preset.name(), () -> {
                    chosenPreset = preset; inspectedAvailable = inspectedMissing = 0; presetMessage = "";
                    inspectedMachine = inspectedMode = ""; presetGrid.clearAllWidgets(); submitPreset(INSPECT_PRESET);
                });
                row.setHoverTooltips(List.of(Component.literal(preset.name()), Component.translatable(PREFIX + "preset_author", preset.author()), Component.literal(preset.savedAt())));
                presetList.addWidget(row);
            }
            if (listing.presets().isEmpty()) presetList.addWidget(center(3, 10, 114, 40, () -> tr("preset_empty")));
            if (listing.unreadable() > 0) presetMessage = tr("preset_invalid", listing.unreadable());
        } catch (Exception error) { presetError(error); }
    }

    private void openPresetDirectory() {
        if (!holder.isRemote()) return;
        try { PatternGeneratorPresets.openDirectory(); } catch (Exception error) { presetError(error); }
    }

    private void presetError(Exception error) {
        presetMessage = tr("preset_error");
        GTLEnhancedcore.LOGGER.warn("Pattern generator preset operation failed", error);
    }

    private void submitPreset(int action) {
        if (chosenPreset == null) return;
        try {
            CompoundTag config = TagParser.parseTag(chosenPreset.configuration());
            int request = ++presetRequest;
            send(action, b -> { b.writeVarInt(request); b.writeNbt(config); b.writeVarInt(chosenPreset.recipes().size());
                chosenPreset.recipes().forEach(id -> b.writeUtf(id, 256)); });
            if (action == APPLY_PRESET) { whiteDirty = false; show(previews); }
        } catch (Exception error) { presetError(error); }
    }

    private void send(int action, Consumer<FriendlyByteBuf> writer) {
        if (holder.isRemote()) writeClientAction(action, writer);
    }

    private void page(int direction) {
        send(PAGE, buffer -> { buffer.writeVarInt(revision); buffer.writeVarInt(direction); });
    }

    private void circuit(int value) {
        send(CIRCUIT, buffer -> buffer.writeVarInt(value));
        show(main);
    }

    private void clearFilters() {
        inputDraft = outputDraft = "";
        whiteDirty = false;
        send(CLEAR, buffer -> {});
    }

    private boolean flushWhite() {
        if (!whiteDirty) return false;
        var input = PatternGeneratorNameSearch.find(inputDraft);
        var output = PatternGeneratorNameSearch.find(outputDraft);
        send(WHITE, buffer -> {
            buffer.writeUtf(inputDraft, 256); buffer.writeUtf(outputDraft, 256);
            buffer.writeLongArray(input.items().toLongArray()); buffer.writeLongArray(input.fluids().toLongArray());
            buffer.writeLongArray(output.items().toLongArray()); buffer.writeLongArray(output.fluids().toLongArray());
        });
        whiteDirty = false;
        ready = false;
        updateControls();
        return true;
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (whiteDirty && System.currentTimeMillis() - editAt >= 250) flushWhite();
        updateControls();
    }

    private void refreshMachine() {
        types = PatternGeneratorRecipes.machineTypes(settings.machine);
        if (types.stream().noneMatch(type -> type.registryName.toString().equals(settings.recipeType))) {
            settings.recipeType = types.isEmpty() ? "" : types.getFirst().registryName.toString();
        }
        if (holder.getPlayer() instanceof ServerPlayer player) {
            typeCounts.clear();
            for (GTRecipeType type : types) typeCounts.put(type.registryName.toString(), PatternGeneratorRecipes.candidates(player,type,settings.onlyMissing).size());
            GTRecipeType type = types.stream().filter(candidate -> candidate.registryName.toString().equals(settings.recipeType)).findFirst().orElse(null);
            all = type == null ? List.of() : PatternGeneratorRecipes.recipes(player,type,settings.onlyMissing);
        }
    }

    private void setMachine(GenericStack machine) {
        if (holder.isRemote() || pendingCount > 0 || queuedTransfers > 0) return;
        settings.machine = machine == null ? ItemStack.EMPTY : ((AEItemKey) machine.what()).toStack(1);
        settings.recipeType = "";
        refreshMachine();
        rebuild(true);
        save();
        push();
    }

    private void setFilter(boolean input, boolean exclude, int slot, GenericStack stack) {
        if (holder.isRemote() || pendingCount > 0 || queuedTransfers > 0 || slot < 0 || slot >= PatternGeneratorSettings.FILTER_SLOTS) return;
        settings.filterSlots(input, exclude)[slot] = stack;
        settings.filterTags(input, exclude)[slot] = "";
        page = 0; rebuild(true); save(); push();
    }

    private void rebuild(boolean resetSelection) {
        matching = ready ? all.stream().filter(entry -> entry.matches(settings)).toList() : List.of();
        review.reset(settings.onlyMissing ? matching : List.of());
        if (settings.onlyMissing) matching=List.of();
        applyMatching(resetSelection);
    }

    private void applyMatching(boolean resetSelection) {
        if (resetSelection) unchecked.clear();
        if (!settings.pending.isEmpty()) {
            Set<String> queued = Set.copyOf(settings.pending);
            unchecked.clear();
            for (var entry : matching) if (!queued.contains(entry.id())) unchecked.add(entry.id());
        }
        if (ready && (!settings.onlyMissing || review.ready()) && restoredSelection != null) {
            unchecked.clear();
            for (var entry : matching) if (!restoredSelection.contains(entry.id())) unchecked.add(entry.id());
            restoredSelection = null;
        }
        count = matching.size();
        selected = (int) matching.stream().filter(entry -> !unchecked.contains(entry.id())).count();
        pendingCount = settings.pending.size();
        queuedTransfers = settings.transferRecipes.size();
        if (queuedTransfers > 0) { matching.forEach(entry -> unchecked.add(entry.id())); selected = 0; }
        page = PatternGeneratorLayout.page(page, count, settings.previewColumns);
        revision++;
        feedback = Component.empty();
        refreshPreview();
    }

    private void refreshPreview() {
        int start = page * PatternGeneratorLayout.capacity(settings.previewColumns);
        previewPage = matching.stream().skip(start).limit(PatternGeneratorLayout.capacity(settings.previewColumns))
                .map(entry -> preview(entry, !unchecked.contains(entry.id()))).toList();
    }

    private static Preview preview(PatternGeneratorRecipes.Entry entry, boolean checked) {
        int tier = Math.max(0, Math.min(GTValues.VN.length - 1, RecipeHelper.getRecipeEUtTier(entry.recipe())));
        return new Preview(entry.id(), entry.circuit(), RecipeHelper.getInputEUt(entry.recipe()), GTValues.VN[tier],
                entry.encodedInputs(), entry.encodedOutputs(), checked);
    }

    private void save() {
        if (holder.isRemote() || holder.isInvalid()) return;
        holder.getHeld().getOrCreateTag().put(PatternGeneratorSettings.TAG, settings.write());
        holder.markAsDirty();
        holder.getPlayer().getInventory().setChanged();
    }

    private void push() {
        if (!holder.isRemote()) writeUpdateInfo(STATE, this::writeState);
    }

    @Override
    public void writeInitialData(FriendlyByteBuf buffer) {
        super.writeInitialData(buffer);
        writeState(buffer);
    }

    @Override
    public void readInitialData(FriendlyByteBuf buffer) {
        super.readInitialData(buffer);
        readState(buffer);
        inputDraft = settings.inputWhite;
        outputDraft = settings.outputWhite;
        if (!inputDraft.isBlank() || !outputDraft.isBlank()) {
            whiteDirty = true;
            editAt = System.currentTimeMillis() - 250;
        }
    }

    @Override
    public void detectAndSendChanges() {
        super.detectAndSendChanges();
        if (running && !holder.isInvalid()) generateBatch();
        if (!holder.isInvalid() && holder.getPlayer() instanceof ServerPlayer player) {
            if (watchingNetwork && !settings.onlyMissing && review.poll(player,false)) push();
            if (!running && settings.onlyMissing && ready && review.poll(player,false)) {
                matching=review.matches();
                Component prior=feedback;
                applyMatching(false);
                feedback=prior;
                push();
            }
            long tick = player.serverLevel().getGameTime();
            if (lastAvailableCheck < 0 || tick - lastAvailableCheck >= 20) {
                lastAvailableCheck = tick;
                int available = PatternGeneratorTransfer.available(player, settings.generatorId);
                if (availablePatterns != available) { availablePatterns = available; push(); }
            }
        }
    }

    @Override
    public void readUpdateInfo(int id, FriendlyByteBuf buffer) {
        if (id == STATE) readState(buffer);
        else if (id == PRESET_FILE) receivePresetFile(buffer);
        else if (id == PRESET_PREVIEW) receivePresetPreview(buffer);
        else super.readUpdateInfo(id, buffer);
    }

    private void writeState(FriendlyByteBuf buffer) {
        var tag = settings.write();
        tag.remove("pending");
        tag.remove("transferRecipes"); tag.remove("transferConfiguration");
        tag.putInt("transferCount", queuedTransfers);
        buffer.writeNbt(tag);
        review.write(buffer);
        buffer.writeVarInt(revision); buffer.writeVarInt(page); buffer.writeVarInt(count); buffer.writeVarInt(selected);
        buffer.writeVarInt(pendingCount); buffer.writeVarInt(generated); buffer.writeBoolean(running); buffer.writeBoolean(ready);
        buffer.writeVarInt(availablePatterns);
        buffer.writeComponent(feedback);
        buffer.writeVarInt(typeCounts.size());
        for (var type : typeCounts.entrySet()) { buffer.writeUtf(type.getKey(), 256); buffer.writeVarInt(type.getValue()); }
        buffer.writeVarInt(previewPage.size());
        for (Preview value : previewPage) writePreview(buffer, value);
    }

    private void readState(FriendlyByteBuf buffer) {
        String oldInput = settings.inputWhite, oldOutput = settings.outputWhite;
        var tag = buffer.readNbt();
        if (tag != null) settings.read(tag);
        review.read(buffer);
        queuedTransfers = tag == null ? 0 : tag.getInt("transferCount");
        if (!whiteDirty && (!oldInput.equals(settings.inputWhite) || !oldOutput.equals(settings.outputWhite))) {
            inputDraft = settings.inputWhite; outputDraft = settings.outputWhite;
        }
        types = PatternGeneratorRecipes.machineTypes(settings.machine);
        revision = buffer.readVarInt(); page = buffer.readVarInt(); count = buffer.readVarInt(); selected = buffer.readVarInt();
        pendingCount = buffer.readVarInt(); generated = buffer.readVarInt(); running = buffer.readBoolean(); ready = buffer.readBoolean();
        availablePatterns = buffer.readVarInt(); feedback = buffer.readComponent();
        typeCounts.clear();
        int size = readSize(buffer, 4096);
        for (int i = 0; i < size; i++) typeCounts.put(buffer.readUtf(256), buffer.readVarInt());
        var values = new ArrayList<Preview>();
        size = readSize(buffer, PatternGeneratorLayout.capacity(10));
        for (int i = 0; i < size; i++) values.add(readPreview(buffer));
        previewPage = List.copyOf(values);
        if (!ready && !whiteDirty) { whiteDirty = true; editAt = System.currentTimeMillis() - 250; }
        if (holder.isRemote()) rebuildGrid();
        updateQueueHelp();
        updateControls();
    }

    private static void writePreview(FriendlyByteBuf buffer, Preview value) {
        buffer.writeUtf(value.id(), 256); buffer.writeVarInt(value.circuit()); buffer.writeLong(value.eut());
        buffer.writeUtf(value.tier(), 32); buffer.writeBoolean(value.checked());
        writeStacks(buffer, value.inputs()); writeStacks(buffer, value.outputs());
    }

    private static Preview readPreview(FriendlyByteBuf buffer) {
        String id = buffer.readUtf(256); int circuit = buffer.readVarInt(); long eut = buffer.readLong();
        String tier = buffer.readUtf(32); boolean checked = buffer.readBoolean();
        return new Preview(id, circuit, eut, tier, readStacks(buffer), readStacks(buffer), checked);
    }

    private static int readSize(FriendlyByteBuf buffer, int maximum) {
        int size = buffer.readVarInt();
        if (size < 0 || size > maximum) throw new IllegalArgumentException("Pattern generator packet size out of bounds");
        return size;
    }

    private static void writeStacks(FriendlyByteBuf buffer, List<GenericStack> stacks) {
        buffer.writeVarInt(stacks.size());
        for (var stack : stacks) buffer.writeNbt(GenericStack.writeTag(stack));
    }

    private static List<GenericStack> readStacks(FriendlyByteBuf buffer) {
        int size = readSize(buffer, 4096);
        var result = new ArrayList<GenericStack>(size);
        for (int i = 0; i < size; i++) {
            var tag = buffer.readNbt();
            var stack = tag == null ? null : GenericStack.readTag(tag);
            if (stack != null) result.add(stack);
        }
        return List.copyOf(result);
    }

    @Override
    public void handleClientAction(int id, FriendlyByteBuf buffer) {
        if (id==WATCH_GRID) {
            if (holder.getPlayer() instanceof ServerPlayer) watchingNetwork=buffer.readBoolean();
            return;
        }
        if (id < TYPE || id > RECHECK_GRID) { super.handleClientAction(id, buffer); return; }
        if (holder.isRemote() || holder.isInvalid()) return;
        if (id>=ONLY_MISSING) {
            if (!(holder.getPlayer() instanceof ServerPlayer player) || buffer.readVarInt()!=revision || running) { push();return; }
            if (id==ONLY_MISSING) {
                if (hasQueue()) { push();return; }
                settings.onlyMissing=!settings.onlyMissing;page=0;refreshMachine();rebuild(false);
            } else if (id==RECHECK_GRID && settings.onlyMissing && hasQueue()) {
                if (review.confirm(player)) {
                    settings.queueNetwork=review.ticket();
                    feedback=Component.translatable(PREFIX+"network_confirmed");revision++;
                } else feedback=Component.translatable(PREFIX+"network_wait");
                save();push();return;
            } else if (id==RECHECK_GRID) rebuild(false);
            if (id!=ONLY_MISSING || settings.onlyMissing) review.poll(player,id==SWITCH_GRID);
            if (settings.onlyMissing) { matching=review.matches();applyMatching(false); }
            save();push();return;
        }
        if (id == EXPORT_PRESET) { exportPreset(buffer); return; }
        if (id == APPLY_PRESET || id == INSPECT_PRESET) { importPreset(id, buffer); return; }
        if (id == COLUMNS) {
            settings.previewColumns = PatternGeneratorLayout.columns(buffer.readVarInt());
            page = 0; refreshPreview(); save(); push(); return;
        }
        if ((id == GENERATE || id == FILL) && orphanedQueue()) { push(); return; }
        if (id == FILL) {
            int expected = buffer.readVarInt();
            if (running || pendingCount > 0 || expected != revision || !ready || !(holder.getPlayer() instanceof ServerPlayer player)) { push(); return; }
            if (!confirmNetwork(player)) return;
            if (settings.transferRecipes.isEmpty() && selected > 0) {
                var chosen = matching.stream().filter(entry -> !unchecked.contains(entry.id())).toList();
                if (chosen.size() > PatternGeneratorPresetFiles.MAX_RECIPES) {
                    feedback = Component.translatable(PREFIX + "fill_too_many", PatternGeneratorPresetFiles.MAX_RECIPES); push(); return;
                }
                settings.transferConfiguration = settings.configuration();
                for (var entry : chosen) { settings.transferRecipes.add(entry.id()); unchecked.add(entry.id()); }
                if (settings.generatorId == null) settings.generatorId = UUID.randomUUID();
                queuedTransfers = settings.transferRecipes.size(); selected = 0;
            }
            availablePatterns = PatternGeneratorTransfer.available(player, settings.generatorId);
            if ((settings.onlyMissing || availablePatterns == 0) && queuedTransfers == 0) { push(); return; }
            settings.transferArmed = true;
            revision++;
            save();
            player.closeContainer();
            player.displayClientMessage(Component.translatable(PREFIX + "fill_hint"), true);
            return;
        }
        if (id == CANCEL) {
            settings.queueNetwork=0; revision++;
            settings.pending.clear(); pendingCount = 0; running = false;
            settings.transferRecipes.clear(); settings.transferConfiguration = new CompoundTag(); queuedTransfers = 0;
            settings.transferArmed = false;
            if (holder.getPlayer() instanceof ServerPlayer player) PatternGeneratorTransfer.cancel(player);
            feedback = Component.translatable(PREFIX + "cancelled");
            save(); push(); return;
        }
        if (id == WHITE) {
            String input = buffer.readUtf(256), output = buffer.readUtf(256);
            BitSet inputItems = readBits(buffer, BuiltInRegistries.ITEM.size());
            BitSet inputFluids = readBits(buffer, BuiltInRegistries.FLUID.size());
            BitSet outputItems = readBits(buffer, BuiltInRegistries.ITEM.size());
            BitSet outputFluids = readBits(buffer, BuiltInRegistries.FLUID.size());
            if ((pendingCount > 0 || queuedTransfers > 0) && (!input.equals(settings.inputWhite) || !output.equals(settings.outputWhite))) { push(); return; }
            settings.inputWhite = input; settings.outputWhite = output;
            copyBits(settings.inputNamedItems, inputItems); copyBits(settings.inputNamedFluids, inputFluids);
            copyBits(settings.outputNamedItems, outputItems); copyBits(settings.outputNamedFluids, outputFluids);
            ready = true;
            rebuild(true); save(); push(); return;
        }
        if (id == GENERATE) {
            int expected = buffer.readVarInt();
            if (running || queuedTransfers > 0 || expected != revision || !ready) { push(); return; }
            if (!(holder.getPlayer() instanceof ServerPlayer player) || !confirmNetwork(player)) return;
            if (settings.pending.isEmpty()) {
                for (var entry : matching) if (!unchecked.contains(entry.id())) settings.pending.add(entry.id());
            }
            if (!settings.pending.isEmpty()) {
                generated = failed = skipped = 0; running = true; pendingCount = settings.pending.size();revision++;
                feedback = Component.empty(); save(); push();
            }
            return;
        }
        if (id == PAGE) {
            int expected = buffer.readVarInt(), direction = buffer.readVarInt();
            if (expected == revision && Math.abs(direction) == 1) {
                page = PatternGeneratorLayout.page(page + direction, count, settings.previewColumns); refreshPreview();
            }
            push(); return;
        }
        if (pendingCount > 0 || queuedTransfers > 0) { push(); return; }
        if (id == TYPE) {
            String chosen = buffer.readUtf(256);
            if (types.stream().anyMatch(type -> type.registryName.toString().equals(chosen))) {
                settings.recipeType = chosen; page = 0; refreshMachine(); rebuild(true); save();
            }
        } else if (id == INCLUDE_TAG) {
            boolean input = buffer.readBoolean(), exclude = buffer.readBoolean();
            int slot = buffer.readVarInt(); String tag = buffer.readUtf(256);
            if (slot >= 0 && slot < PatternGeneratorSettings.FILTER_SLOTS) {
                settings.filterTags(input, exclude)[slot] = PatternGeneratorSettings.validTag(settings.filterSlots(input, exclude)[slot], tag);
                page = 0; rebuild(true); save();
            }
        } else if (id == CIRCUIT) {
            int chosen = buffer.readVarInt();
            if (chosen >= PatternGeneratorFilter.NO_CIRCUIT && chosen <= 32) {
                settings.circuit = chosen; page = 0; rebuild(true); save();
            }
        } else if (id == CLEAR) {
            settings.clearFilters(); ready = true; rebuild(true); save();
        } else if (id == SELECT) {
            int expected = buffer.readVarInt();
            String chosen = buffer.readUtf(256);
            if (expected == revision && matching.stream().anyMatch(entry -> entry.id().equals(chosen))) {
                if (!unchecked.remove(chosen)) unchecked.add(chosen);
                selected = (int) matching.stream().filter(entry -> !unchecked.contains(entry.id())).count();
                refreshPreview();
            }
        } else if (id == SELECT_ALL) {
            int expected = buffer.readVarInt();
            boolean checked = buffer.readBoolean();
            if (expected == revision) {
                unchecked.clear();
                if (!checked) matching.forEach(entry -> unchecked.add(entry.id()));
                selected = checked ? count : 0; refreshPreview();
            }
        }
        push();
    }

    private void exportPreset(FriendlyByteBuf buffer) {
        int expected = buffer.readVarInt(); String name = buffer.readUtf(48).strip();
        if (!(holder.getPlayer() instanceof ServerPlayer player)) return;
        if (expected != revision || !ready || pendingCount > 0 || selected <= 0 || name.isEmpty()) {
            writeUpdateInfo(PRESET_FILE, b -> b.writeBoolean(false)); return;
        }
        var ids = matching.stream().filter(entry -> !unchecked.contains(entry.id())).map(PatternGeneratorRecipes.Entry::id).toList();
        var config = settings.configuration();
        try {
            var preset = PatternGeneratorPresetFiles.create(name, player.getName().getString(), player.getUUID().toString(), config.toString(), ids);
            // Match the local-file limit before asking the client to persist it.
            PatternGeneratorPresetFiles.decode(PatternGeneratorPresetFiles.encode(preset));
            writeUpdateInfo(PRESET_FILE, b -> {
                b.writeBoolean(true); b.writeUtf(preset.name(), 48); b.writeUtf(preset.author(), 64);
                b.writeUtf(preset.authorId(), 64); b.writeUtf(preset.savedAt(), 64); b.writeNbt(config); writeIds(b, ids);
            });
        } catch (RuntimeException invalid) { writeUpdateInfo(PRESET_FILE, b -> b.writeBoolean(false)); }
    }

    private void receivePresetFile(FriendlyByteBuf buffer) {
        boolean requested = saveRequested;
        saveRequested = false;
        if (!buffer.readBoolean()) { if (requested) presetMessage = tr("preset_save_rejected"); return; }
        String name = buffer.readUtf(48), author = buffer.readUtf(64), uuid = buffer.readUtf(64), date = buffer.readUtf(64);
        CompoundTag config = buffer.readNbt(); List<String> ids = readIds(buffer);
        if (!holder.isRemote() || !requested || config == null) return;
        try {
            // Whitelist configuration fields once more; files never contain live queues or tool identities.
            var safe = new PatternGeneratorSettings(); safe.applyConfiguration(config);
            PatternGeneratorPresets.save(new PatternGeneratorPresetFiles.Preset(name, author, uuid, date, safe.configuration().toString(), ids));
            presetMessage = tr("preset_saved");
        } catch (Exception error) { presetError(error); }
    }

    private static void writeIds(FriendlyByteBuf buffer, List<String> ids) {
        buffer.writeVarInt(ids.size()); for (String id : ids) buffer.writeUtf(id, 256);
    }

    private static List<String> readIds(FriendlyByteBuf buffer) {
        int size = readSize(buffer, PatternGeneratorPresetFiles.MAX_RECIPES);
        var ids = new LinkedHashSet<String>();
        for (int i = 0; i < size; i++) {
            String id = buffer.readUtf(256);
            if (ResourceLocation.tryParse(id) == null) throw new IllegalArgumentException("Invalid preset recipe ID");
            ids.add(id);
        }
        return List.copyOf(ids);
    }

    private void importPreset(int action, FriendlyByteBuf buffer) {
        int request = 0;
        try {
            request = buffer.readVarInt();
            CompoundTag config = buffer.readNbt(); List<String> ids = readIds(buffer);
            if (config == null || config.toString().length() > 65536 || ids.isEmpty()) throw new IllegalArgumentException("Empty preset");
            var candidate = new PatternGeneratorSettings(); candidate.applyConfiguration(config);
            List<GTRecipeType> supported = PatternGeneratorRecipes.machineTypes(candidate.machine);
            GTRecipeType type = supported.stream().filter(t -> t.registryName.toString().equals(candidate.recipeType)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unsupported machine/mode in preset"));
            if (!(holder.getPlayer() instanceof ServerPlayer player)) return;
            Set<String> wanted = Set.copyOf(ids);
            List<PatternGeneratorRecipes.Entry> available = PatternGeneratorRecipes.recipes(player,type,candidate.onlyMissing).stream()
                    .filter(entry -> wanted.contains(entry.id())).toList();
            if (action == INSPECT_PRESET) {
                int token = request;
                List<Preview> samples = available.stream().limit(150).map(entry -> preview(entry, false)).toList();
                writeUpdateInfo(PRESET_PREVIEW, b -> {
                    b.writeVarInt(token); b.writeBoolean(true); b.writeItem(candidate.machine);
                    b.writeUtf(PatternGeneratorRecipes.typeTranslation(type), 256);
                    b.writeVarInt(available.size()); b.writeVarInt(ids.size() - available.size());
                    b.writeVarInt(samples.size()); for (var value : samples) writePreview(b, value);
                });
            } else {
                if (pendingCount > 0 || queuedTransfers > 0 || running) { push(); return; }
                settings.applyConfiguration(candidate.configuration());
                settings.inputNamedItems.clear(); settings.inputNamedFluids.clear();
                settings.outputNamedItems.clear(); settings.outputNamedFluids.clear();
                restoredSelection = wanted;
                ready = settings.inputWhite.isBlank() && settings.outputWhite.isBlank();
                page = 0; refreshMachine(); rebuild(true); save(); push();
            }
        } catch (RuntimeException invalid) {
            if (action == INSPECT_PRESET) {
                int token = request;
                writeUpdateInfo(PRESET_PREVIEW, b -> { b.writeVarInt(token); b.writeBoolean(false); });
            } else { feedback = Component.translatable(PREFIX + "preset_unavailable"); push(); }
        }
    }

    private void receivePresetPreview(FriendlyByteBuf buffer) {
        int request = buffer.readVarInt(); boolean valid = buffer.readBoolean();
        if (!valid) {
            if (request == presetRequest) { inspectedAvailable = 0; presetMessage = tr("preset_unavailable"); }
            return;
        }
        ItemStack machine = buffer.readItem(); String mode = buffer.readUtf(256);
        int available = buffer.readVarInt(), missing = buffer.readVarInt(), size = readSize(buffer, 150);
        var samples = new ArrayList<Preview>(); for (int i = 0; i < size; i++) samples.add(readPreview(buffer));
        if (!holder.isRemote() || request != presetRequest || chosenPreset == null) return;
        inspectedMachine = machine.getHoverName().getString(); inspectedMode = Component.translatable(mode).getString();
        inspectedAvailable = available; inspectedMissing = missing;
        presetGrid.clearAllWidgets();
        for (int i = 0; i < samples.size(); i++) presetGrid.addWidget(recipeCell(samples.get(i), i % 6 * 24, i / 6 * 19, 22, false));
        presetGrid.setScrollYOffset(0);
        presetMessage = available > samples.size() ? tr("preset_sample", samples.size()) : missing > 0 ? tr("preset_missing") : "";
    }


    private static BitSet readBits(FriendlyByteBuf buffer, int size) {
        BitSet bits = BitSet.valueOf(buffer.readLongArray(null, (size + 63) / 64));
        if (bits.length() > size) bits.clear(size, bits.length());
        return bits;
    }

    private static void copyBits(BitSet target, BitSet source) { target.clear(); target.or(source); }

    private boolean confirmNetwork(ServerPlayer player) {
        if (!settings.onlyMissing) return true;
        if (hasQueue() && settings.queueNetwork!=review.ticket() || !review.confirm(player)) {
            feedback=Component.translatable(PREFIX+"network_wait");
            push();return false;
        }
        settings.queueNetwork=review.ticket();
        return true;
    }

    private void generateBatch() {
        if (!(holder.getPlayer() instanceof ServerPlayer player)) return;
        var view=settings.onlyMissing ? PatternLookup.open(player,false) : null;
        if (view!=null && !view.writable(settings.queueNetwork)) {
            if (view.network().ticket()==settings.queueNetwork && view.state()==PatternQuery.Status.SCANNING) return;
            running=false;
            feedback=Component.translatable(PREFIX+"network_wait");
            save();push();return;
        }
        for (int index = 0; index < BATCH_PER_TICK && !settings.pending.isEmpty(); index++) {
            String id = settings.pending.getFirst();
            var entry = (view==null?matching:all).stream().filter(candidate -> candidate.id().equals(id)).findFirst().orElse(null);
            if (entry == null || PatternLookup.resolve(player,settings.recipeType,id) != entry.recipe()) {
                running = false;
                feedback = Component.translatable(PREFIX + "recipes_changed");
                break;
            }
            try {
                if (view!=null) {
                    var state=view.check(entry.recipe()).status();
                    if (state==PatternQuery.Status.PRESENT || state==PatternQuery.Status.STORED) {
                        settings.pending.removeFirst();unchecked.add(id);skipped++;continue;
                    }
                    if (state!=PatternQuery.Status.ABSENT || !entry.matches(settings)) {
                        running=false;feedback=Component.translatable(PREFIX+"network_wait");break;
                    }
                }
                if (types.stream().noneMatch(type -> type == entry.recipe().recipeType)
                        || !entry.recipe().recipeType.registryName.toString().equals(settings.recipeType))
                    throw new IllegalArgumentException("Recipe no longer belongs to the selected machine mode");
                ItemStack pattern = PatternGeneratorRecipes.encode(entry, player);
                if (pattern.isEmpty()) throw new IllegalStateException("Recipe cannot be encoded: " + id);
                PatternGeneratorTransfer.mark(pattern, settings);
                player.getInventory().placeItemBackInInventory(pattern);
                generated++;
            } catch (RuntimeException error) {
                failed++;
                GTLEnhancedcore.LOGGER.error("Pattern generator could not encode recipe {}", id, error);
            }
            settings.pending.removeFirst();
            unchecked.add(id);
        }
        pendingCount = settings.pending.size();
        availablePatterns = PatternGeneratorTransfer.available(player, settings.generatorId);
        selected = (int) matching.stream().filter(entry -> !unchecked.contains(entry.id())).count();
        refreshPreview();
        if (settings.pending.isEmpty()) {
            running = false;
            settings.queueNetwork=0;
            feedback = settings.onlyMissing ? Component.translatable(PREFIX+"network_result",generated,skipped,failed)
                    : Component.translatable(PREFIX + (failed == 0 ? "result" : "result_failed"), generated, failed);
            player.displayClientMessage(feedback, true);
        }
        save(); push();
    }

}
