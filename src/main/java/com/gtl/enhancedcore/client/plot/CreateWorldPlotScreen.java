package com.gtl.enhancedcore.client.plot;

import com.gtl.enhancedcore.common.gui.GuiStyle;
import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlotLayout;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import com.gtl.enhancedcore.common.world.plot.CampusPresetRegistry;
import com.mojang.logging.LogUtils;
import java.util.*;
import java.util.function.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/** A local recipe workbench. No terrain or creation state is changed before confirmation. */
public final class CreateWorldPlotScreen extends Screen {
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();
    private static final String KEY = "gtl_enhancedcore.create_world_plot.";
    private static final String[] PAGES = {"page_presets", "page_layout", "page_roads", "page_materials", "page_height"};
    private static final String[] MATERIAL_KEYS = {"ground", "plot_edge_block", "road_block", "border_block", "line_block", "marker_block"};
    private static final int[] COLORS = {0xffd4d5ce,0xffe06101,0xffa9309f,0xff2489c7,
            0xfff0af15,0xff5ea819,0xffd5658f,0xff36393d,0xff7d7d73,0xff157788,
            0xff64209c,0xff2c2e8f,0xff603b20,0xff495b24,0xff8e2020,0xff101114};
    private static final int INK = GuiStyle.DARK_TEXT, MUTED = GuiStyle.DARK_SECONDARY, GOLD = GuiStyle.DARK_WARNING;
    private final Screen parent;
    private final WorldCreationUiState state;
    private final Consumer<PlotSettings> accepted;
    private final Component confirmLabel;
    private final Map<String,String> inputs = new HashMap<>();
    private final CampusGallery gallery = new CampusGallery();
    private boolean enlarged;
    private int photoX, photoY, photoW, photoH, mapX, mapY, mapSize, infoX, infoWidth;
    private final PlotPreviewRenderer.Cached single = new PlotPreviewRenderer.Cached();
    private final PlotPreviewRenderer.Cached four = new PlotPreviewRenderer.Cached();
    private final Map<PlotSettings.RoadPreset,PlotPreviewRenderer.Cached> thumbnails = new EnumMap<>(PlotSettings.RoadPreset.class);
    private final List<Label> labels = new ArrayList<>();
    private final List<AbstractWidget> editorWidgets = new ArrayList<>(), fixedWidgets = new ArrayList<>();
    private final Map<AbstractWidget,Integer> contentY = new IdentityHashMap<>();
    private PlotSettings draft, validatedPreview;
    private int page, materialTarget, left, top, bodyWidth, bodyHeight;
    private int editorX, editorY, editorWidth, editorBottom, previewX, previewY, previewWidth, scroll, contentHeight, diagramY = -1;
    private final int[] pageScroll = new int[PAGES.length];
    private record Range(String key, int page, int min, int max) {}
    private static final Range SURFACE = new Range("surface_y", 4, -63, 319);
    private static final Range BEDROCK = new Range("bedrock_y", 4, -64, 318);
    private static final List<Range> RANGES = List.of(
            new Range("size", 1, 1, 11), new Range("plot_edge_width", 1, 0, 8), new Range("marker_size", 1, 0, 5),
            new Range("road_width", 2, 1, 32), new Range("border_width", 2, 0, 8),
            new Range("dash_length", 2, 1, 32), new Range("dash_gap", 2, 1, 32),
            SURFACE, BEDROCK);
    private final Map<Range, EditBox> fields = new HashMap<>();
    private Range invalidField;
    private int dragOffset = -1;
    private Component error = CommonComponents.EMPTY;
    private FlatButton done, share;
    private boolean building, grid, presetLoading, presetLoadFailed;
    private int presetLoadGeneration;
    private String campusCountKey = "";
    private int campusCount = -1, campusCountGeneration;
    private boolean campusCountLoading, campusCountFailed;
    private record Label(Component text, int x, int y, int maxWidth, boolean heading) {}

    public CreateWorldPlotScreen(CreateWorldScreen parent) {
        super(tr("title")); this.parent = parent; state = parent.getUiState();
        accepted = null; confirmLabel = tr("confirm");
        draft = CreateWorldPlotState.get(state); validatedPreview = draft; resetInputs();
    }
    /** Reuses the same live editor for personal dimensions and server templates. */
    public CreateWorldPlotScreen(Screen parent, PlotSettings initial, Component title,
                                 Component confirmLabel, Consumer<PlotSettings> accepted) {
        super(title);
        this.parent = Objects.requireNonNull(parent); this.state = null;
        this.accepted = Objects.requireNonNull(accepted); this.confirmLabel = Objects.requireNonNull(confirmLabel);
        draft = Objects.requireNonNull(initial); validatedPreview = draft; resetInputs();
    }
    private static net.minecraft.network.chat.MutableComponent tr(String key, Object... args) { return Component.translatable(KEY + key, args); }
    private void resetInputs() {
        inputs.put("ground", draft.groundBlock()); inputs.put("road_block", draft.roadBlock());
        inputs.put("plot_edge_block", draft.plotEdgeBlock()); inputs.put("plot_edge_width", "" + draft.plotEdgeWidth());
        inputs.put("border_block", draft.borderBlock()); inputs.put("marker_block", draft.markerBlock());
        inputs.put("line_block", draft.lineBlock()); inputs.put("size", "" + draft.plotChunks());
        inputs.put("road_width", "" + draft.roadWidth()); inputs.put("border_width", "" + draft.borderWidth());
        inputs.put("marker_size", "" + draft.markerSize()); inputs.put("dash_length", "" + draft.dashLength());
        inputs.put("dash_gap", "" + draft.dashGap()); inputs.put("bedrock_y", "" + draft.bedrockY());
        inputs.put("surface_y", "" + draft.surfaceY());
    }
    @Override protected void init() {
        building = true; fields.clear(); dragOffset = -1; labels.clear(); editorWidgets.clear(); fixedWidgets.clear(); contentY.clear(); diagramY = -1;
        gallery.select(draft.isCampus() ? draft.campusPresetId() : "");
        if (enlarged && gallery.size() > 0) {
            initViewer();
            building = false;
            return;
        }
        enlarged = false;
        bodyWidth = Math.min(700, width - 12); bodyHeight = Math.min(420, height - 12);
        left = (width - bodyWidth) / 2; top = (height - bodyHeight) / 2;
        editorX = left + 10; editorY = top + 54; previewY = editorY; editorBottom = top + bodyHeight - 46;
        int usableWidth = bodyWidth - 38;
        editorWidth = draft.isCampus() ? usableWidth - Math.min(usableWidth * 51 / 100, (editorBottom - previewY - 50) * 16 / 9)
                : usableWidth * 56 / 100;
        previewX = editorX + editorWidth + 18; previewWidth = left + bodyWidth - 10 - previewX;
        int tabWidth = (bodyWidth - 32) / PAGES.length;
        for (int i = 0; i < PAGES.length; i++) {
            int selected = i;
            fixed(() -> tr(PAGES[selected]), editorX + i * (tabWidth + 3), top + 27, tabWidth, 20,
                    () -> { page = selected; rebuildWidgets(); }, () -> page == selected);
        }
        scroll = pageScroll[page];
        contentHeight = switch (page) { case 0 -> presetsPage(); case 1 -> layoutPage(); case 2 -> roadsPage(); case 3 -> materialsPage(); default -> heightPage(); };
        int buttonWidth = Math.min(130, bodyWidth / 3);
        done = fixed(() -> confirmLabel, left + bodyWidth - buttonWidth - 12, top + bodyHeight - 27, buttonWidth, 20, this::commit, () -> true);
        fixed(() -> CommonComponents.GUI_CANCEL, left + 12, top + bodyHeight - 27, 58, 20, this::onClose, () -> false);
        share = fixed(() -> tr("share_presets"), left + 76, top + bodyHeight - 27, Math.min(100, bodyWidth - buttonWidth - 100), 20,
                this::openShare, () -> false);
        fixed(() -> draft.isCampus() ? tr("campus_map_button") : tr(grid ? "grid_on" : "grid_off"),
                previewX, top + 4, previewWidth, 19,
                () -> { if (draft.isCampus()) openCampusPlan(); else grid = !grid; },
                () -> !draft.isCampus() && grid);
        if (draft.isCampus()) initCampusPreview();
        building = false; validate(); updateScroll(scroll);
    }
    private int presetsPage() {
        edit(() -> tr("custom_layout"), editorX, 0, editorWidth, 23, () -> {
            if (draft.isCampus()) selectTerrainPreset(PlotSettings.defaults());
            else { presetLoadFailed = false; page = 1; rebuildWidgets(); }
        }, () -> !draft.isCampus()).setTooltip(Tooltip.create(tr("custom_hint")));
        int y = 27;
        for (var definition : CampusPresetRegistry.creationDefinitions()) {
            edit(() -> Component.translatable(definition.nameKey()), editorX, y, editorWidth, 23,
                    () -> selectTerrainPreset(definition), () -> definition.id().equals(draft.campusPresetId()))
                    .setTooltip(Tooltip.create(Component.translatable(definition.descriptionKey())));
            y += 27;
        }
        return draft.isCampus() ? campusIntro(y + 5) : hint(tr("custom_hint"), y + 4);
    }
    private void selectTerrainPreset(PlotSettings settings) {
        presetLoadFailed = false;
        draft = settings; validatedPreview = draft; resetInputs();
        pageScroll[page] = scroll; page = 1; pageScroll[page] = 0; rebuildWidgets();
    }
    private int campusIntro(int y) {
        var definition = selectedDefinition();
        y = heading(definition.id() + "_verse", y);
        return hint(Component.translatable(definition.descriptionKey()), y);
    }

    private boolean compactCampusLayout() {
        return draft.isCampus() && page == 1 && editorBottom - editorY < 210;
    }

    private int campusLayout() {
        var definition = selectedDefinition();
        var choices = CampusPresetRegistry.creationDefinitions();
        int labelWidth = choices.stream().mapToInt(item -> font.width(Component.translatable(item.nameKey())))
                .max().orElse(0) + 10;
        int capacity = Math.max(1, Math.min(choices.size(), (editorWidth + 4) / (labelWidth + 4)));
        // At minimum GUI width English names can otherwise hide even the last choice off-screen.
        boolean wrap = capacity == 1 && choices.size() > 1 && editorWidth >= 120;
        if (wrap) capacity = 2;
        int rows = (choices.size() + capacity - 1) / capacity;
        int columns = (choices.size() + rows - 1) / rows;
        int y = 0;
        for (int start = 0; start < choices.size(); start += columns) {
            int count = Math.min(columns, choices.size() - start);
            int h = 21;
            List<List<FormattedCharSequence>> lines = new ArrayList<>();
            if (wrap) {
                int maxWidth = (editorWidth + 4) / count - 14;
                for (int col = 0; col < count; col++) {
                    var name = Component.translatable(choices.get(start + col).nameKey());
                    var parts = font.split(name, maxWidth);
                    h = Math.max(h, 6 + parts.size() * (font.lineHeight + 1));
                    lines.add(parts);
                }
            }
            for (int col = 0; col < count; col++) {
                var item = choices.get(start + col);
                int x = col * (editorWidth + 4) / count;
                int w = (col + 1) * (editorWidth + 4) / count - x - 4;
                var button = edit(() -> Component.translatable(item.nameKey()), editorX + x, y, w, h, () -> {
                    if (!item.id().equals(draft.campusPresetId())) selectTerrainPreset(item);
                }, () -> item.id().equals(draft.campusPresetId()));
                if (wrap) button.wrappedName = lines.get(col);
                if (!item.id().equals(definition.id())) button.setTooltip(Tooltip.create(Component.translatable(item.descriptionKey())));
            }
            y += h + 3;
        }
        boolean compact = compactCampusLayout();
        y = campusIntro(y + (compact ? 2 : 6));
        y = heading(definition.id() + "_courts", y + (compact ? 3 : 5));
        y = hint(presetHint(definition, "districts_hint"), y);
        y = hint(presetHint(definition, "ae_hint"), y);
        y = hint(tr("gallery_build_note"), y);
        var plan = edit(() -> tr("campus_open_plan"), editorX, y + 2, editorWidth, 21, this::openCampusPlan, () -> false);
        plan.setTooltip(Tooltip.create(presetHint(definition, "controller_hint")));
        y += 26;
        int leftWidth = editorWidth;
        if (definition.engine().equals("woodland_sites")) {
            int half = (editorWidth - 4) / 2;
            boolean together = Math.max(font.width(tr("campus_frames_on")), font.width(tr("campus_frames_off"))) + 10 <= half
                    && font.width(tr("campus_free_plots")) + 10 <= half;
            leftWidth = together ? half : editorWidth;
            FlatButton frames = edit(() -> tr(draft.showMachineFrames() ? "campus_frames_on" : "campus_frames_off"),
                    editorX, y, leftWidth, 20,
                    () -> { draft = draft.withMachineFrames(!draft.showMachineFrames()); validate(); rebuildWidgets(); },
                    () -> draft.showMachineFrames());
            frames.setTooltip(Tooltip.create(tr("campus_frames_hint")));
            if (!together) y += 24;
        }
        edit(() -> tr("campus_free_plots"), editorX + editorWidth - leftWidth, y, leftWidth, 20,
                () -> selectTerrainPreset(PlotSettings.defaults()), () -> false);
        return y + (compact ? 21 : 23);
    }

    private int layoutPage() {
        if (draft.isCampus()) return campusLayout();
        int y = heading("plot_dimensions", 0);
        int columns = editorWidth < 180 ? 4 : 5;
        int w = (editorWidth - 3 * (columns - 1)) / columns;
        for (int i = 1; i <= 11; i++) {
            int size = i;
            edit(() -> Component.literal(size + "×" + size), editorX + ((i-1)%columns)*(w+3), y + ((i-1)/columns)*23,
                    w, 20, () -> { inputs.put("size", "" + size); validate(); rebuildWidgets(); }, () -> draft.plotChunks() == size);
        }
        y += 74; number("size", editorX, y, editorWidth, true); y += 42;
        y = heading("center_markers", y);
        int half = (editorWidth - 6) / 2;
        number("plot_edge_width", editorX, y, half, true);
        FlatButton edgeColor = edit(() -> tr("edit_plot_edge_color"), editorX + half + 6, y + 13, half, 20,
                () -> { pageScroll[page] = scroll; materialTarget = 1; page = 3; pageScroll[3] = 0; rebuildWidgets(); }, () -> false);
        edgeColor.indicator = () -> colorOf(inputs.get("plot_edge_block"));
        y += 42;
        options("marker_mode", List.of(PlotSettings.MarkerMode.values()), () -> draft.markerMode(),
                value -> draft = draft.withMarkerMode(value), y, 3, true); y += 28;
        number("marker_size", editorX, y, editorWidth, draft.markerMode() != PlotSettings.MarkerMode.NONE); y += 42;
        y = hint(tr("marker_auto_hint"), y);
        return y + 8;
    }
    private static PlotSettings settingsFor(CampusPresetRegistry.Definition definition) {
        // Resolve the terrain here so the first count, bounds check and preview do not parse it on the render thread.
        var settings = PlotSettings.fileCampus(definition.id());
        FileCampus.of(definition.id());
        return settings;
    }
    private void selectTerrainPreset(CampusPresetRegistry.Definition definition) {
        if (presetLoading) return;
        presetLoading = true;
        setFocused(null);
        int generation = ++presetLoadGeneration;
        presetLoadFailed = false;
        error = CommonComponents.EMPTY;
        if (done != null) done.active = false;
        if (share != null) share.active = false;
        CompletableFuture.supplyAsync(() -> settingsFor(definition), Util.backgroundExecutor())
                .whenComplete((settings, failure) -> minecraft.execute(() -> {
                    if (generation != presetLoadGeneration || minecraft.screen != this) return;
                    presetLoading = false;
                    if (failure != null) {
                        LOGGER.error("Failed to load campus preset {}", definition.id(), failure);
                        presetLoadFailed = true;
                        error = tr("preset_load_failed");
                        validate();
                        return;
                    }
                    error = CommonComponents.EMPTY;
                    campusCountKey = settings.campusKey();
                    campusCount = settings.campusPlotCount();
                    campusCountLoading = false;
                    campusCountFailed = false;
                    campusCountGeneration++;
                    draft = settings; validatedPreview = settings; resetInputs();
                    pageScroll[page] = scroll; page = 1; pageScroll[page] = 0; rebuildWidgets();
                }));
    }
    private int campusCountForDisplay(PlotSettings settings) {
        String key = settings.campusKey();
        if (key.equals(campusCountKey) && campusCount >= 0) return campusCount;
        if (!key.equals(campusCountKey)) {
            campusCountKey = key;
            campusCount = -1;
            campusCountFailed = false;
            campusCountLoading = false;
            campusCountGeneration++;
        }
        if (!campusCountLoading && !campusCountFailed) {
            campusCountLoading = true;
            int generation = ++campusCountGeneration;
            CompletableFuture.supplyAsync(settings::campusPlotCount, Util.backgroundExecutor())
                    .whenComplete((count, failure) -> minecraft.execute(() -> {
                        if (generation != campusCountGeneration || minecraft.screen != this) return;
                        campusCountLoading = false;
                        if (failure != null) {
                            LOGGER.error("Failed to read campus preview count for {}", settings.campusPresetId(), failure);
                            campusCountFailed = true;
                            return;
                        }
                        campusCount = count;
                        if (page == 1) rebuildWidgets();
                    }));
        }
        return -1;
    }
    private CampusPresetRegistry.Definition selectedDefinition() {
        return CampusPresetRegistry.get(draft.campusPresetId());
    }
    private static Component presetHint(CampusPresetRegistry.Definition definition, String suffix) {
        return tr(definition.id() + "_" + suffix);
    }
    private int roadsPage() {
        if (draft.isCampus()) return hint(presetHint(selectedDefinition(), "authored"), heading("page_roads", campusIntro(0) + 6)) + 10;
        int y = heading("road_templates", 0);
        y = hint(tr("road_templates_hint"), y);
        int columns = editorWidth >= 380 ? 3 : 2, gap = 5, w = (editorWidth - (columns-1)*gap) / columns;
        var values = new PlotSettings.RoadPreset[] { PlotSettings.RoadPreset.HIGHWAY, PlotSettings.RoadPreset.CITY,
                PlotSettings.RoadPreset.STONE, PlotSettings.RoadPreset.GARDEN, PlotSettings.RoadPreset.NEON,
                PlotSettings.RoadPreset.MINIMAL };
        for (int i = 0; i < values.length; i++) {
            var preset = values[i];
            FlatButton card = edit(() -> tr("preset_" + preset.name().toLowerCase(Locale.ROOT)), editorX + (i%columns)*(w+gap),
                    y + (i/columns)*37, w, 32, () -> applyRoadPreset(preset), () -> matchesPreset(preset));
            card.preset = preset;
            card.setTooltip(Tooltip.create(tr("road_templates_hint")));
        }
        y += ((values.length + columns-1)/columns)*37 + 7;
        y = heading("road_layout", y);
        y = hint(tr("road_layout_hint"), y);
        options("road_layout", List.of(PlotSettings.RoadStyle.HIGHWAY, PlotSettings.RoadStyle.AVENUE,
                PlotSettings.RoadStyle.GARDEN, PlotSettings.RoadStyle.OUTLINE, PlotSettings.RoadStyle.NONE),
                () -> canonical(draft.roadStyle()), value -> draft = draft.withRoadStyle(value), y, 3, true); y += 50;
        int half = (editorWidth-6)/2;
        number("road_width", editorX, y, half, roadsEnabled());
        number("border_width", editorX+half+6, y, half, draft.roadStyle() != PlotSettings.RoadStyle.NONE); y += 45;
        y = heading("lane_markings", y);
        boolean lines = roadsEnabled();
        y = hint(tr(lines ? "lane_markings_hint" : "markings_unavailable"), y);
        options("line_style", List.of(PlotSettings.LineStyle.values()), () -> draft.lineStyle(), value -> {
            draft = draft.withLineStyle(value);
            if (value == PlotSettings.LineStyle.DOUBLE && parseOr("road_width", draft.roadWidth()) < 2) inputs.put("road_width", "2");
        }, y, 3, lines); y += 50;
        boolean dashed = lines && (draft.lineStyle() == PlotSettings.LineStyle.DASHED || draft.lineStyle() == PlotSettings.LineStyle.CROSSWALK);
        number("dash_length", editorX, y, half, dashed);
        number("dash_gap", editorX+half+6, y, half, dashed); y += 43;
        FlatButton palette = edit(() -> tr("edit_lane_color"), editorX, y, editorWidth, 21,
                () -> { pageScroll[page] = scroll; materialTarget = 4; page = 3; pageScroll[3] = 0; rebuildWidgets(); }, () -> false);
        palette.active = lines && draft.lineStyle() != PlotSettings.LineStyle.NONE;
        return y + 29;
    }
    private static PlotSettings.RoadStyle canonical(PlotSettings.RoadStyle style) {
        return style == PlotSettings.RoadStyle.RING || style == PlotSettings.RoadStyle.BOULEVARD ? PlotSettings.RoadStyle.HIGHWAY : style;
    }
    private boolean roadsEnabled() { return draft.roadStyle() != PlotSettings.RoadStyle.NONE && draft.roadStyle() != PlotSettings.RoadStyle.OUTLINE; }
    private boolean matchesPreset(PlotSettings.RoadPreset preset) {
        PlotSettings other = draft.withRoadPreset(preset);
        return draft.roadBlock().equals(other.roadBlock()) && draft.borderBlock().equals(other.borderBlock())
                && draft.lineBlock().equals(other.lineBlock()) && canonical(draft.roadStyle()) == canonical(other.roadStyle())
                && draft.roadWidth() == other.roadWidth() && draft.borderWidth() == other.borderWidth()
                && draft.lineStyle() == other.lineStyle() && draft.dashLength() == other.dashLength() && draft.dashGap() == other.dashGap();
    }
    private void applyRoadPreset(PlotSettings.RoadPreset preset) {
        draft = draft.withRoadPreset(preset);
        for (String key : List.of("road_block", "border_block", "line_block", "road_width", "border_width", "dash_length", "dash_gap"))
            inputs.put(key, switch (key) { case "road_block" -> draft.roadBlock(); case "border_block" -> draft.borderBlock();
                case "line_block" -> draft.lineBlock(); case "road_width" -> ""+draft.roadWidth(); case "border_width" -> ""+draft.borderWidth();
                case "dash_length" -> ""+draft.dashLength(); default -> ""+draft.dashGap(); });
        validate(); rebuildWidgets();
    }
    private int materialsPage() {
        if (draft.isCampus()) return hint(presetHint(selectedDefinition(), "materials"), heading("page_materials", campusIntro(0) + 6)) + 10;
        int y = heading("material_surface", 0), columns = editorWidth >= 280 ? 3 : 2, gap = 4;
        int w = (editorWidth - (columns-1)*gap) / columns;
        for (int i=0;i<MATERIAL_KEYS.length;i++) {
            int target = i;
            FlatButton button = edit(() -> tr(MATERIAL_KEYS[target]), editorX+(i%columns)*(w+gap), y+(i/columns)*24,
                    w, 21, () -> { materialTarget = target; rebuildWidgets(); }, () -> materialTarget == target);
            button.indicator = () -> colorOf(inputs.get(MATERIAL_KEYS[target]));
        }
        y += ((MATERIAL_KEYS.length+columns-1)/columns)*24 + 10;
        String slot = MATERIAL_KEYS[materialTarget];
        y = heading("concrete_palette", y);
        y = hint(blockName(inputs.get(slot)), y);
        int cols = 8, chip = Math.min(26, (editorWidth - (cols-1)*2)/cols);
        for (int i=0;i<16;i++) {
            String id = "minecraft:" + PlotSettings.CONCRETE_COLORS.get(i) + "_concrete";
            FlatButton swatch = edit(() -> blockName(id), editorX+(i%cols)*(chip+2), y+(i/cols)*(chip+2), chip, chip,
                    () -> { inputs.put(slot,id); validate(); rebuildWidgets(); }, () -> id.equals(inputs.get(slot)));
            swatch.swatch = COLORS[i]; swatch.setTooltip(Tooltip.create(blockName(id)));
        }
        y += ((16+cols-1)/cols)*(chip+2)+8;
        if (slot.equals("marker_block")) {
            y = heading("marker_lighting", y);
            for (int i=0;i<2;i++) {
                String id = i==0 ? "minecraft:sea_lantern" : "minecraft:glowstone";
                edit(() -> blockName(id), editorX+i*((editorWidth-4)/2+4), y, (editorWidth-4)/2, 22,
                        () -> { inputs.put(slot,id); validate(); rebuildWidgets(); }, () -> id.equals(inputs.get(slot)));
            }
            y += 30;
        }
        return hint(tr("palette_hint"),y)+8;
    }
    private int heightPage() {
        int y = heading("world_layers",draft.isCampus() ? campusIntro(0) + 6 : 0);
        y = hint(draft.isCampus() ? tr("height_campus_hint", FileCampus.of(draft.campusPresetId()).minimumDepth(),
                selectedDefinition().dimensions().get("defaultSurfaceY")) : tr("height_custom_hint"),y);
        number("surface_y",editorX,y,editorWidth, true); y += 44;
        number("bedrock_y",editorX,y,editorWidth, true); y += 44;
        y = hint(draft.isCampus() ? tr("height_campus_frame", FileCampus.of(draft.campusPresetId()).maxHeight())
                : tr("height_range"), y);
        edit(() -> tr("height_defaults"),editorX,y+4,editorWidth,21,() -> {
            var defaults = draft.isCampus() ? PlotSettings.fileCampus(draft.campusPresetId()) : PlotSettings.defaults();
            inputs.put("bedrock_y", Integer.toString(defaults.bedrockY()));
            inputs.put("surface_y", Integer.toString(defaults.surfaceY()));
            validate(); rebuildWidgets(); },() -> false);
        y += 38;
        y = heading("layer_section",y);
        diagramY = y;
        return y+73;
    }
    private int heading(String key,int y) {
        return paragraph(tr(key), y, true);
    }
    private int hint(Component text,int y) {
        return paragraph(text, y, false);
    }
    private int paragraph(Component text, int y, boolean heading) {
        for (var line : font.split(text,editorWidth-2)) {
            // Keep components, including inherited translations, available to narration and tooltips.
            StringBuilder shown = new StringBuilder();
            line.accept((index, style, codePoint) -> { shown.appendCodePoint(codePoint); return true; });
            labels.add(new Label(Component.literal(shown.toString()),editorX,y,editorWidth,heading)); y+=12;
        }
        if (heading) return y + (compactCampusLayout() ? 2 : 6);
        return y + (compactCampusLayout() ? 3 : 5);
    }
    // Each field shows the absolute range for this campus. The two heights must also fit together.
    private Range bounds(Range field) {
        if (!draft.isCampus() || field != SURFACE && field != BEDROCK) return field;
        var campus = FileCampus.of(draft.campusPresetId());
        int depth = campus.minimumDepth(), top = SURFACE.max - campus.maxHeight();
        return field == SURFACE
                ? new Range(field.key, field.page, BEDROCK.min + depth, top)
                : new Range(field.key, field.page, BEDROCK.min, top - depth);
    }
    private Component fieldTitle(Range field, Range limits) {
        if (limits == field) return tr(field.key);
        return tr(field == SURFACE ? "surface_level" : "foundation_level",
                tr("height_campus_bounds", limits.min, limits.max));
    }
    private void number(String key,int x,int y,int w,boolean enabled) {
        Range range = RANGES.stream().filter(r -> r.key.equals(key)).findFirst().orElseThrow();
        Range limits = bounds(range);
        Component title = fieldTitle(range, limits);
        // A disabled option must not trap an unfinished edit behind a disabled field.
        enabled |= !inRange(limits);
        labels.add(new Label(title,x,y,w,false));
        FlatButton minus = edit(() -> Component.literal("−"),x,y+13,18,20,() -> step(range,-1),() -> false);
        EditBox box = new EditBox(font,x+24,editorY+y+18,Math.max(12,w-48),12,title);
        fields.put(range, box);
        box.setMaxLength(16); box.setBordered(false); box.setTextColor(INK); box.setTextColorUneditable(0xff777974);
        box.setValue(inputs.get(key)); box.active=enabled; box.setEditable(enabled);
        box.setTooltip(Tooltip.create(switch (key) {
            case "marker_size" -> tr("marker_auto_hint");
            case "road_width", "border_width" -> tr("width_hint");
            default -> title;
        }));
        box.setResponder(value -> { inputs.put(key,value); presetLoadFailed = false; validate(); });
        registerEditor(box,y+18);
        FlatButton plus = edit(() -> Component.literal("+"),x+w-18,y+13,18,20,() -> step(range,1),() -> false);
        minus.active=enabled; plus.active=enabled;
    }
    private void step(Range field, int delta) {
        String key = field.key;
        Range limits = bounds(field);
        int min = limits.min, max = limits.max;
        if (draft.isCampus() && (field == SURFACE || field == BEDROCK)) {
            int gap = FileCampus.of(draft.campusPresetId()).minimumDepth();
            if (field == SURFACE && inRange(bounds(BEDROCK))) min = number(BEDROCK.key) + gap;
            if (field == BEDROCK && inRange(bounds(SURFACE))) max = number(SURFACE.key) - gap;
        }
        int value = parseOr(key, min);
        int next = value < min ? min : value > max ? max : Math.max(min, Math.min(max, value + delta));
        fields.forEach((range, box) -> { if (range.key.equals(key)) box.setValue(Integer.toString(next)); });
    }
    private int parseOr(String key,int fallback) { try { return Integer.parseInt(inputs.get(key)); } catch (RuntimeException e) { return fallback; } }
    private <T> void options(String key,List<T> values,Supplier<T> getter,Consumer<T> setter,int y,int columns,boolean enabled) {
        int gap=3,w=(editorWidth-(columns-1)*gap)/columns;
        for(int i=0;i<values.size();i++) {
            T value=values.get(i);
            FlatButton option=edit(() -> display(value),editorX+(i%columns)*(w+gap),y+(i/columns)*24,w,21,
                    () -> { setter.accept(value); validate(); rebuildWidgets(); },() -> getter.get()==value);
            option.active=enabled; option.setTooltip(Tooltip.create(enabled ? tr(key).append(": ").append(display(value)) : tr("markings_unavailable")));
        }
    }
    private Component display(Object value) {
        if(value==PlotSettings.MarkerMode.NONE) return tr("marker_none");
        return tr(((Enum<?>)value).name().toLowerCase(Locale.ROOT));
    }
    private static Component blockName(String id) {
        ResourceLocation key=ResourceLocation.tryParse(id);
        return key!=null && BuiltInRegistries.BLOCK.containsKey(key) ? BuiltInRegistries.BLOCK.get(key).getName() : Component.literal(id);
    }
    private static int colorOf(String id) {
        for(int i=0;i<16;i++) if(id.equals("minecraft:"+PlotSettings.CONCRETE_COLORS.get(i)+"_concrete")) return COLORS[i];
        return id.equals("minecraft:sea_lantern") ? 0xffb7e3dc : 0xffe5b565;
    }
    private int number(String key) { return Integer.parseInt(inputs.get(key)); }
    private PlotSettings candidate() {
        if (draft.isCampus()) return draft.withLevels(number("bedrock_y"), number("surface_y"));
        return new PlotSettings(number("size"),inputs.get("ground"),inputs.get("road_block"),inputs.get("border_block"),
                inputs.get("marker_block"),draft.roadStyle(),number("road_width"),draft.markerMode(),number("marker_size"),
                number("bedrock_y"),number("surface_y"),inputs.get("line_block"),draft.lineStyle(),number("dash_length"),number("dash_gap"),number("border_width"),
                inputs.get("plot_edge_block"),number("plot_edge_width"),draft.showMachineFrames());
    }
    private boolean inRange(Range range) {
        int value = parseOr(range.key, Integer.MIN_VALUE);
        return value >= range.min && value <= range.max;
    }
    private Component inputError() {
        for (Range range : RANGES) {
            if (draft.isCampus() && range.page != 4) continue;
            var limits = bounds(range);
            if (!inRange(limits)) {
                invalidField = range;
                if (range == SURFACE && draft.isCampus() && parseOr(range.key, limits.min) > limits.max)
                    return tr("campus_limit", limits.max);
                Component name = limits == range ? tr(range.key)
                        : tr(range == SURFACE ? "surface_level" : "foundation_level", "");
                return tr("field_error", tr(PAGES[range.page]), name, limits.min, limits.max);
            }
        }
        int surface = number("surface_y"), bedrock = number("bedrock_y");
        int minimum = draft.isCampus() ? FileCampus.of(draft.campusPresetId()).minimumDepth() : 1;
        if (surface - bedrock < minimum) {
            invalidField = BEDROCK;
            return draft.isCampus() ? tr("campus_depth", minimum) : tr("invalid_height");
        }
        return CommonComponents.EMPTY;
    }
    private void validate() {
        if (building) return;
        invalidField = null;
        error = presetLoadFailed ? tr("preset_load_failed") : inputError();
        if (error.equals(CommonComponents.EMPTY)) {
            try {
                PlotSettings next = candidate();
                if (next.isAvailableForCreation()) { draft = next; validatedPreview = next; }
                else error = Component.translatable("gtl_enhancedcore.personal_plot.retired_preset");
            } catch (IllegalArgumentException invalid) { error = tr("invalid_settings"); }
        }
        fields.forEach((range, box) -> box.setTextColor(range == invalidField ? GuiStyle.DARK_ERROR : INK));
        boolean valid=!presetLoadFailed && error.equals(CommonComponents.EMPTY);
        if(done!=null) done.active=!presetLoading && valid && (state == null || CreateWorldPlotState.isSkyblock(state));
        if(share!=null) share.active=!presetLoading && valid;
    }
    private void commit() {
        validate(); if(!done.active) return;
        if (state != null) CreateWorldPlotState.put(state,draft);
        minecraft.setScreen(parent);
        if (accepted != null) accepted.accept(draft);
    }
    private void openShare() {
        validate(); if(!share.active) return;
        minecraft.setScreen(new PlotPresetShareScreen(this,draft,settings -> { draft=settings; validatedPreview=settings; resetInputs(); }));
    }
    @Override public void onClose() {
        if (enlarged) toggleViewer();
        else minecraft.setScreen(parent);
    }
    @Override public void removed() {
        presetLoadGeneration++;
        campusCountGeneration++;
        presetLoading = campusCountLoading = false;
        gallery.close();
        single.close();
        four.close();
        thumbnails.values().forEach(PlotPreviewRenderer.Cached::close);
    }
    @Override public void tick() { for(var child:editorWidgets) if(child instanceof EditBox box) box.tick(); }
    private void updateScroll(int value) {
        scroll=Math.max(0,Math.min(value,Math.max(0,contentHeight-(editorBottom-editorY)))); pageScroll[page]=scroll;
        for(var widget:editorWidgets) {
            widget.setY(editorY+contentY.get(widget)-scroll);
            widget.visible = draft.isCampus() && page == 1
                    ? widget.getY() >= editorY && widget.getY() + widget.getHeight() <= editorBottom
                    : widget.getY() + widget.getHeight() > editorY && widget.getY() < editorBottom;
            if(!widget.visible && getFocused()==widget) setFocused(null);
        }
    }
    @Override public boolean mouseScrolled(double mx,double my,double amount) {
        if (!presetLoading && amount != 0 && (enlarged || overPhoto(mx, my))) {
            gallery.step(amount > 0 ? -1 : 1);
            return true;
        }
        if(inEditor(mx,my)) { updateScroll(scroll-(int)Math.round(amount*24)); return true; }
        return super.mouseScrolled(mx,my,amount);
    }
    private boolean inEditor(double mx,double my) { return !enlarged && mx>=editorX && mx<editorX+editorWidth && my>=editorY && my<editorBottom; }
    private int thumbHeight() {
        int height = editorBottom - editorY;
        return Math.max(10, height * height / contentHeight);
    }
    private void dragScroll(double my) {
        int height = editorBottom - editorY;
        updateScroll((int)Math.round((my - editorY - dragOffset) * (contentHeight - height) / (height - thumbHeight())));
    }
    private void focusError() {
        if (page != invalidField.page) { page = invalidField.page; rebuildWidgets(); }
        EditBox box = fields.get(invalidField);
        if (box != null) { updateScroll(contentY.get(box) - 20); setFocused(box); }
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (!presetLoading && button == 0 && overPhoto(mx, my)) { toggleViewer(); return true; }
        if (!presetLoading && button == 0 && overMap(mx, my)) { openCampusPlan(); return true; }
        if (!enlarged && !presetLoading && button == 0) {
            if (invalidField != null && mx >= editorX && mx < previewX + previewWidth
                    && my >= editorBottom + 4 && my < editorBottom + 18) { focusError(); return true; }
            int height = editorBottom - editorY;
            if (contentHeight > height && mx >= editorX + editorWidth + 3 && mx < previewX - 4
                    && my >= editorY && my < editorBottom) {
                int thumb = thumbHeight();
                int offset = (int)my - editorY - scroll * (height - thumb) / (contentHeight - height);
                dragOffset = offset >= 0 && offset < thumb ? offset : thumb / 2;
                dragScroll(my); return true;
            }
        }
        List<AbstractWidget> widgets=inEditor(mx,my) ? editorWidgets : fixedWidgets;
        for(var widget:widgets) if(widget.visible && widget.active
                && (!presetLoading || widget == fixedWidgets.get(PAGES.length + 1)) && widget.mouseClicked(mx,my,button)) {
            // A button may have rebuilt the screen. Never restore focus to its discarded instance.
            if(editorWidgets.contains(widget) || fixedWidgets.contains(widget)) setFocused(widget);
            if(button==0) setDragging(true); return true;
        }
        setFocused(null); return false;
    }
    @Override public boolean mouseReleased(double mx,double my,int button) {
        if (dragOffset >= 0) { dragOffset = -1; return true; }
        boolean handled = false;
        List<AbstractWidget> widgets = new ArrayList<>(editorWidgets); widgets.addAll(fixedWidgets);
        for (var widget : widgets) {
            if (widget.visible) handled |= widget.mouseReleased(mx, my, button);
        }
        setDragging(false);
        return handled;
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy) {
        if (dragOffset >= 0) { dragScroll(my); return true; }
        if(editorWidgets.contains(getFocused()) && !inEditor(mx,my)) return false;
        return super.mouseDragged(mx,my,button,dx,dy);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if(key==256) { onClose(); return true; }
        if(presetLoading) return true;
        if (gallery.size() > 1 && !(getFocused() instanceof EditBox) && (key == 263 || key == 262)) {
            gallery.step(key == 263 ? -1 : 1); return true;
        }
        if (enlarged) return super.keyPressed(key, scan, modifiers);
        if (key == 266 || key == 267) {
            updateScroll(scroll + (key == 266 ? -1 : 1) * (editorBottom - editorY - 20)); return true;
        }
        if ((key == 257 || key == 335) && invalidField != null && !(getFocused() instanceof FlatButton)) {
            focusError(); return true;
        }
        if ((key == 264 || key == 265) && getFocused() instanceof EditBox box) {
            fields.forEach((range, field) -> {
                if (field == box) step(range, (key == 265 ? 1 : -1) * (hasShiftDown() ? 10 : 1));
            });
            return true;
        }
        if(key==258) {
            List<AbstractWidget> order=new ArrayList<>(fixedWidgets.subList(0,PAGES.length)); order.addAll(editorWidgets);
            order.addAll(fixedWidgets.subList(PAGES.length,fixedWidgets.size())); order.removeIf(widget -> !widget.active);
            if(order.isEmpty()) return true;
            int index=order.indexOf(getFocused()), step=hasShiftDown() ? -1 : 1;
            AbstractWidget next=order.get(Math.floorMod(index < 0 && step < 0 ? -1 : index+step,order.size()));
            if(editorWidgets.contains(next)) {
                int y=contentY.get(next);
                if(y<scroll) updateScroll(y-3);
                else if(y+next.getHeight()>scroll+editorBottom-editorY) updateScroll(y+next.getHeight()-(editorBottom-editorY)+3);
            }
            setFocused(next); next.setFocused(true); return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        if (enlarged) { renderViewer(g, mx, my, partial); return; }
        renderDirtBackground(g);
        g.fillGradient(0,0,width,height,0xb0161719,0xe00c0d0f);
        panel(g,left,top,bodyWidth,bodyHeight,GuiStyle.DARK_PANEL);
        g.fill(left+2,top+2,left+bodyWidth-2,top+24,0xff30363d);
        int titleSpace = previewX - editorX - 5;
        g.drawString(font,font.plainSubstrByWidth(title.getString(), titleSpace),editorX,top+9,INK,false);
        if(font.width(title)+16+font.width(tr("subtitle")) <= titleSpace)
            g.drawString(font,tr("subtitle"),editorX+font.width(title)+16,top+9,MUTED,false);
        panel(g,editorX-4,editorY-4,editorWidth+8,editorBottom-editorY+8,0xff20252a);
        panel(g,previewX-4,previewY-4,previewWidth+8,editorBottom-previewY+8,0xff181d22);
        g.enableScissor(editorX,editorY,editorX+editorWidth,editorBottom);
        for(Label label:labels) {
            int y=editorY+label.y-scroll;
            if (draft.isCampus() ? y < editorY || y + font.lineHeight > editorBottom : y + 12 < editorY || y >= editorBottom) continue;
            if(label.heading) {
                g.drawString(font,font.plainSubstrByWidth(label.text.getString(),label.maxWidth),label.x,y,GOLD,false);
                int start=label.x+font.width(label.text)+6;
                if(start<label.x+label.maxWidth) g.fill(start,y+5,label.x+label.maxWidth,y+6,0xff454744);
            } else g.drawString(font,font.plainSubstrByWidth(label.text.getString(),label.maxWidth),label.x,y,MUTED,false);
        }
        if(diagramY >= 0) {
            int y = editorY + diagramY - scroll;
            g.fill(editorX,y,editorX+editorWidth,y+14,0xff333f4b);
            g.fill(editorX,y+15,editorX+editorWidth,y+45,colorOf(validatedPreview.groundBlock()));
            g.fill(editorX,y+46,editorX+editorWidth,y+59,0xff525355);
            g.renderOutline(editorX,y+46,editorWidth,13,0xff28292b);
            g.drawString(font,tr("surface_level",validatedPreview.surfaceY()),editorX+4,y+3,INK,false);
            g.drawString(font,tr(validatedPreview.isCampus() ? "campus_layers" : "layers",validatedPreview.concreteLayers()),editorX+4,y+25,INK,true);
            g.drawString(font,tr("foundation_level",validatedPreview.bedrockY()),editorX+4,y+48,INK,false);
        }
        for(var child:editorWidgets) if(child.visible) {
            if(child instanceof EditBox box) {
                panel(g,box.getX()-3,box.getY()-4,box.getWidth()+6,20,0xff151a1e);
                boolean invalid = fields.get(invalidField) == box;
                if(box.isFocused() || invalid) g.renderOutline(box.getX()-3,box.getY()-4,box.getWidth()+6,20,invalid ? GuiStyle.DARK_ERROR : GOLD);
            }
            child.render(g,inEditor(mx,my)?mx:-1000,inEditor(mx,my)?my:-1000,partial);
        }
        g.disableScissor();
        if(contentHeight>editorBottom-editorY) {
            int vh=editorBottom-editorY, thumb=thumbHeight();
            int sy=editorY+scroll*(vh-thumb)/Math.max(1,contentHeight-vh);
            g.fill(editorX+editorWidth+5,editorY,editorX+editorWidth+11,editorBottom,0xff13171b);
            g.fill(editorX+editorWidth+5,sy,editorX+editorWidth+11,sy+thumb,0xff929080);
        }
        Component previewTip = drawPreviews(g, mx, my);
        int statusY=top+bodyHeight-40;
        int displayedCampusCount = validatedPreview.isCampus() ? campusCountForDisplay(validatedPreview) : 0;
        Component status=presetLoading ? tr("preset_loading") : error.equals(CommonComponents.EMPTY) ? validatedPreview.isCampus()
                ? tr("campus_selected_status", Component.translatable(selectedDefinition().nameKey()),
                        displayedCampusCount < 0 ? "…" : displayedCampusCount, validatedPreview.surfaceY())
                : tr("live_status",validatedPreview.plotBlocks(),validatedPreview.surfaceY()) : error;
        g.drawString(font,font.plainSubstrByWidth(status.getString(),bodyWidth-24),left+12,statusY,error.equals(CommonComponents.EMPTY)?MUTED:0xffffa69c,false);
        for(var widget:fixedWidgets) widget.render(g,mx,my,partial);
        if (my >= statusY && my < statusY + 10 && (invalidField != null || font.width(status) > bodyWidth - 24)) {
            Component tip = invalidField == null ? status : status.copy().append("\n").append(tr("fix_hint"));
            g.renderTooltip(font,font.split(tip,Math.min(240,bodyWidth-24)),mx,my);
        } else if (previewTip != null) g.renderTooltip(font,font.split(previewTip,200),mx,my);
        else if (my >= top + 4 && my < top + 24 && mx >= editorX && mx < previewX && font.width(title) > titleSpace)
            g.renderTooltip(font,font.split(title,200),mx,my);
    }
    private Component drawPreviews(GuiGraphics g, int mx, int my) {
        if (validatedPreview.isCampus()) return drawCampusPreviews(g, mx, my);
        int y = previewY + 3, height = editorBottom - y;
        boolean detailed = height >= 185 && previewWidth >= 160;
        int pixels = Math.min((previewWidth - 14) / 2, height - (detailed ? 111 : 70));
        int x = previewX + (previewWidth - pixels * 2 - 8) / 2;
        preview(g, single, x, y, pixels, 1);
        preview(g, four, x + pixels + 8, y, pixels, 2);
        int sy = y + pixels + 18;
        int road = PlotLayout.effectiveRoadWidth(validatedPreview);
        int curb = PlotLayout.effectiveBorderWidth(validatedPreview);
        Component[] details = {tr("preview_dimensions", validatedPreview.plotChunks(), validatedPreview.plotChunks(), validatedPreview.plotBlocks()),
                tr("layers", validatedPreview.concreteLayers()), tr("effective_width", road), tr("effective_curb", curb)};
        Component tip = null;
        int columnWidth = (previewWidth - 6) / 2;
        if (mx >= previewX && mx < previewX + previewWidth && my >= sy && my < sy + (detailed ? 52 : 13)) {
            var summary = details[0].copy();
            for (int i = 1; i < details.length; i++) summary.append("\n").append(details[i]);
            tip = summary;
        }
        if (detailed) {
            for (Component line : details) {
                g.drawString(font,font.plainSubstrByWidth(line.getString(),previewWidth-6),previewX+3,sy,MUTED,false);
                sy += 13;
            }
        } else {
            Component line = tr("width_summary", road, curb);
            g.drawString(font,font.plainSubstrByWidth(line.getString(),previewWidth-6),previewX+3,sy,MUTED,false);
            sy += 13;
        }
        String[] materials = {validatedPreview.groundBlock(), validatedPreview.plotEdgeBlock(), validatedPreview.roadBlock(),
                validatedPreview.borderBlock(), validatedPreview.lineBlock(), validatedPreview.markerBlock()};
        for (int i = 0; i < materials.length; i++) {
            int lx = previewX + 3 + i % 2 * columnWidth, ly = sy + i / 2 * 13;
            g.fill(lx,ly+1,lx+9,ly+10,colorOf(materials[i]));
            g.renderOutline(lx,ly+1,9,9,0xffb8c0cc);
            Component full = tr(MATERIAL_KEYS[i]).append(" · ").append(blockName(materials[i]));
            Component label = font.width(full) <= columnWidth - 12 ? full : tr("legend_" + MATERIAL_KEYS[i]);
            g.drawString(font,font.plainSubstrByWidth(label.getString(),columnWidth-12),lx+12,ly+1,INK,false);
            if (mx >= lx && mx < lx + columnWidth && my >= ly && my < ly + 13) tip = full;
        }
        return tip;
    }
    private void preview(GuiGraphics g,PlotPreviewRenderer.Cached cache,int x,int y,int size,int plots) {
        cache.draw(g,validatedPreview,x,y,size,plots,grid);
        Component label = tr(plots == 1 ? "preview_single" : "preview_four");
        if (font.width(label) > size) label = Component.literal(plots == 1 ? "1×1" : "2×2");
        g.drawString(font,label,x+(size-font.width(label))/2,y+size+4,MUTED,false);
    }

    private void openCampusPlan() {
        minecraft.setScreen(new CampusPlanScreen(this, draft));
    }
    private void toggleViewer() {
        enlarged = !enlarged;
        setFocused(null);
        rebuildWidgets();
    }
    private void galleryButtons(int x, int y, int available, int h) {
        int arrow = available < 150 ? 19 : Math.min(74, (available - 10) / 3);
        boolean full = arrow >= Math.max(font.width(tr("gallery_previous")), font.width(tr("gallery_next"))) + 10;
        var previous = fixed(() -> full ? tr("gallery_previous") : Component.literal("<"),
                x, y, arrow, h, () -> gallery.step(-1), () -> false);
        fixed(() -> tr(enlarged ? "gallery_return" : "gallery_zoom"), x + arrow + 3, y, available - 2 * arrow - 6, h,
                this::toggleViewer, () -> false);
        var next = fixed(() -> full ? tr("gallery_next") : Component.literal(">"),
                x + available - arrow, y, arrow, h, () -> gallery.step(1), () -> false);
        previous.active = next.active = gallery.size() > 1;
        if (!full) {
            previous.setTooltip(Tooltip.create(tr("gallery_previous")));
            next.setTooltip(Tooltip.create(tr("gallery_next")));
        }
    }
    private void initCampusPreview() {
        if (gallery.size() == 0) {
            mapSize = Math.min(previewWidth - 4, editorBottom - previewY - 22);
            mapX = previewX + (previewWidth - mapSize) / 2;
            mapY = previewY + 2;
            return;
        }
        photoW = previewWidth;
        photoH = photoW * 9 / 16;
        photoX = previewX;
        photoY = previewY;
        int available = editorBottom - photoY - photoH - 7;
        mapSize = Math.min(available, Math.min(118, previewWidth * 37 / 100));
        mapX = previewX + 1;
        mapY = photoY + photoH + 5 + (available - mapSize) / 2;
        infoX = mapX + mapSize + 8;
        infoWidth = previewX + previewWidth - infoX - 1;
        galleryButtons(infoX, mapY + mapSize - 18, infoWidth, 18);
    }
    private void initViewer() {
        photoW = Math.min(width - 12, (height - 54) * 16 / 9);
        photoH = photoW * 9 / 16;
        photoX = (width - photoW) / 2;
        photoY = 21 + (height - 54 - photoH) / 2;
        int row = Math.min(width - 12, 252);
        galleryButtons((width - row) / 2, photoY + photoH + 6, row, 21);
    }
    private boolean overPhoto(double x, double y) {
        return gallery.size() > 0 && x >= photoX && x < photoX + photoW && y >= photoY && y < photoY + photoH;
    }
    private boolean overMap(double x, double y) {
        return !enlarged && draft.isCampus() && x >= mapX && x < mapX + mapSize && y >= mapY && y < mapY + mapSize;
    }
    private Component photoTitle() {
        return tr(draft.campusPresetId() + "_photo_" + gallery.current().key());
    }
    private Component photoKind() {
        return tr(gallery.current().built() ? "gallery_built" : "gallery_empty");
    }
    private void photo(GuiGraphics g) {
        g.fill(photoX, photoY, photoX + photoW, photoY + photoH, 0xff111519);
        if (!gallery.draw(g, photoX, photoY, photoW, photoH)) {
            g.drawCenteredString(font, tr(gallery.failed() ? "preview_failed" : "preview_loading"),
                    photoX + photoW / 2, photoY + photoH / 2 - 5, gallery.failed() ? GuiStyle.DARK_ERROR : MUTED);
        }
    }
    private void renderViewer(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0xff0b0e11);
        photo(g);
        Component title = Component.translatable(selectedDefinition().nameKey()).append("  ·  ").append(photoTitle());
        int y = photoY - 14;
        int counterX = photoX + photoW - font.width(gallery.counter());
        int kindX = counterX - font.width(photoKind()) - 10;
        int space = kindX - photoX - 8;
        g.drawString(font, font.plainSubstrByWidth((font.width(title) <= space ? title : photoTitle()).getString(), space),
                photoX, y, INK, false);
        g.drawString(font, photoKind(), kindX, y, gallery.current().built() ? GOLD : GuiStyle.DARK_ACCENT, false);
        g.drawString(font, gallery.counter(), counterX, y, MUTED, false);
        for (var button : fixedWidgets) button.render(g, mx, my, partial);
    }

    private Component drawCampusPreviews(GuiGraphics g, int mx, int my) {
        single.draw(g, validatedPreview, mapX, mapY, mapSize, 2, false);
        if (gallery.size() == 0) {
            g.drawCenteredString(font, tr("gallery_overview"), mapX + mapSize / 2, mapY + mapSize + 6, INK);
            return overMap(mx, my) ? tr("campus_open_plan") : null;
        }

        photo(g);
        int bottom = photoY + photoH;
        int counterX = photoX + photoW - font.width(gallery.counter()) - 5;
        var caption = font.split(photoTitle(), counterX - photoX - 10);
        int lines = Math.min(2, caption.size());
        int first = bottom - 13 - (lines - 1) * 11;
        g.fillGradient(photoX, first - 9, photoX + photoW, bottom, 0x00101418, 0xef101418);
        for (int i = 0; i < lines; i++)
            g.drawString(font, caption.get(i), photoX + 5, first + i * 11, INK, true);
        g.drawString(font, gallery.counter(), counterX, bottom - 13, INK, true);
        var bounds = FileCampus.of(draft.campusPresetId()).bounds();
        var spot = gallery.current();
        int x = mapX + (spot.x() - bounds.minX()) * mapSize / bounds.width();
        int y = mapY + (spot.z() - bounds.minZ()) * mapSize / bounds.depth();
        if (bounds.contains(spot.x(), spot.z())) {
            g.fill(x - 2, y - 2, x + 3, y + 3, 0xff332319);
            g.fill(x - 1, y - 1, x + 2, y + 2, GOLD);
            g.fill(x, y, x + 1, y + 1, 0xfffff5ce);
        }
        int gap = Math.min(18, (mapSize - 20) / 2);
        int line = mapY + Math.max(0, (mapSize - 19 - 2 * gap) / 2);
        Component detail = tr(spot.built() ? "gallery_built_detail" : "gallery_empty_detail");
        Component overview = tr("gallery_overview_size", bounds.width(), bounds.depth());
        if (font.width(overview) > infoWidth) overview = tr("gallery_overview_hint");
        g.drawString(font, font.width(detail) <= infoWidth ? detail : photoKind(), infoX, line + 1,
                spot.built() ? GOLD : GuiStyle.DARK_ACCENT, false);
        g.drawString(font, font.width(overview) <= infoWidth ? overview : tr("gallery_overview"),
                infoX, line + gap + 1, MUTED, false);
        if (overMap(mx, my)) {
            g.renderOutline(mapX - 1, mapY - 1, mapSize + 2, mapSize + 2, GOLD);
            return tr("gallery_map_tip", bounds.width(), bounds.depth());
        }
        if (overPhoto(mx, my)) {
            g.renderOutline(photoX, photoY, photoW, photoH, GOLD);
            return photoTitle().copy().append("\n").append(detail).append("\n").append(tr("gallery_controls"));
        }
        return null;
    }
    static void panel(GuiGraphics g,int x,int y,int w,int h,int fill) {
        g.fill(x,y,x+w,y+h,0xff101316); g.fill(x+1,y+1,x+w-1,y+h-1,fill);
        g.fill(x+1,y+1,x+w-1,y+2,0xff68717a); g.fill(x+1,y+2,x+2,y+h-1,0xff505962);
    }
    private FlatButton fixed(Supplier<Component> text,int x,int y,int w,int h,Runnable action,BooleanSupplier selected) {
        FlatButton button=addRenderableWidget(new FlatButton(text,x,y,w,h,action,selected)); fixedWidgets.add(button); return button;
    }
    private FlatButton edit(Supplier<Component> text,int x,int y,int w,int h,Runnable action,BooleanSupplier selected) {
        FlatButton button=new FlatButton(text,x,editorY+y,w,h,action,selected); registerEditor(button,y); return button;
    }
    private void registerEditor(AbstractWidget widget,int y) { addRenderableWidget(widget); editorWidgets.add(widget); contentY.put(widget,y); }
    private final class FlatButton extends AbstractButton {
        private final Supplier<Component> text; private final Runnable action; private final BooleanSupplier selected;
        private List<FormattedCharSequence> wrappedName;
        private int swatch; private IntSupplier indicator; private PlotSettings.RoadPreset preset;
        FlatButton(Supplier<Component> text,int x,int y,int w,int h,Runnable action,BooleanSupplier selected) {
            super(x,y,w,h,text.get()); this.text=text; this.action=action; this.selected=selected;
        }
        @Override public void onPress() {
            boolean wasEnlarged = enlarged;
            int oldPage = page;
            int index = editorWidgets.indexOf(this);
            int tab = fixedWidgets.indexOf(this);
            action.run();
            if (minecraft.screen != CreateWorldPlotScreen.this || presetLoading || wasEnlarged != enlarged) return;
            if (tab >= 0 && tab < PAGES.length) CreateWorldPlotScreen.this.setFocused(fixedWidgets.get(tab));
            else if (oldPage == page && index >= 0 && index < editorWidgets.size()) {
                var replacement = editorWidgets.get(index);
                if (replacement.active && replacement.visible) CreateWorldPlotScreen.this.setFocused(replacement);
            }
        }
        @Override protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) { setMessage(text.get()); defaultButtonNarrationText(output); }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial) {
            Component message=text.get(); setMessage(message); boolean chosen=selected.getAsBoolean(), hover=isHoveredOrFocused();
            panel(g,getX(),getY(),width,height,!active?0xff272c30:chosen?0xff3d5054:hover?0xff474e53:0xff3b434b);
            if(chosen) { g.fill(getX()+1,getY()+2,getX()+3,getY()+height-2,GOLD); g.fill(getX()+2,getY()+height-2,getX()+width-1,getY()+height-1,0xff9f8f67); }
            if(hover && active) g.renderOutline(getX(),getY(),width,height,0xffb4ac98);
            if(swatch!=0) {
                g.fill(getX()+3,getY()+3,getX()+width-3,getY()+height-3,swatch);
                if(chosen) { g.renderOutline(getX()+1,getY()+1,width-2,height-2,INK); g.fill(getX()+width-8,getY()+3,getX()+width-3,getY()+8,0xff161a1d); g.drawString(font,Component.literal("+"),getX()+width-8,getY()+2,INK,false); }
                return;
            }
            if (wrappedName != null) {
                int step = font.lineHeight + 1;
                int y = getY() + (height - wrappedName.size() * step) / 2 + 1;
                for (var line : wrappedName) {
                    g.drawString(font, line, getX() + (width - font.width(line)) / 2, y,
                            chosen ? 0xfff2e5c3 : INK, false);
                    y += step;
                }
                return;
            }
            int tx=getX()+4, remaining=width-8;
            if(preset!=null && width>=90) {
                int side=Math.min(width<100?16:24,height-8);
                PlotSettings thumbnailSettings = draft.withRoadPreset(preset).withPlotChunks(3).withMarkerMode(PlotSettings.MarkerMode.NONE);
                thumbnails.computeIfAbsent(preset,p -> new PlotPreviewRenderer.Cached()).draw(g,thumbnailSettings,tx,getY()+4,side,1,false);
                tx+=side+5; remaining-=side+5;
            } else if(indicator!=null) { g.fill(tx,getY()+6,tx+7,getY()+height-6,indicator.getAsInt()); tx+=12; remaining-=12; }
            String shown=font.plainSubstrByWidth(message.getString(),Math.max(1,remaining));
            int textX=(preset!=null && width>=90) || indicator!=null ? tx : getX()+(width-font.width(shown))/2;
            g.drawString(font,shown,textX,getY()+(height-8)/2,!active?0xff777d7f:chosen?0xfff2e5c3:INK,false);
            if(!shown.equals(message.getString())) setTooltip(Tooltip.create(message));
        }
    }
}
