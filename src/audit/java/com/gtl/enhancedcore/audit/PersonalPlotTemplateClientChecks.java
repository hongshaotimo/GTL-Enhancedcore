package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.gtl.enhancedcore.client.plot.CreateWorldPlotScreen;
import com.gtl.enhancedcore.client.plot.PlotPresetShareScreen;
import com.gtl.enhancedcore.common.world.plot.CampusPresetRegistry;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Production editor at the title screen. No worlds, network, clipboard or persistence. */
@Mod("enhancedcore_audit")
public final class PersonalPlotTemplateClientChecks {
    private static final String ROOT_PROPERTY = "gtl.enhancedcore.previewNavigationRoot";
    private static final String OUTPUT = "personal-plot-template-checks.json";
    private static final String KEY = "gtl_enhancedcore.create_world_plot.";
    private static final String PARK = "natural_woodland_v11";
    private static final int[][] SIZES = {{960, 600, 2}, {1280, 720, 3}, {640, 480, 2}};
    private final List<String> checks = new ArrayList<>(), failures = new ArrayList<>();
    private final List<Map<String, Object>> screenshots = new ArrayList<>();
    private Path directory;
    private Screen parent;
    // Keep inherited member references on vanilla Screen for standalone audit reobfuscation.
    private Screen editor;
    private PlotSettings lastValid;
    private int sizeIndex, stage, frames, ticks, submissions;
    private boolean done;

    public PersonalPlotTemplateClientChecks() {
        if (!Boolean.getBoolean("gtl.enhancedcore.personalPlotTemplateAudit")) return;
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::render);
    }

    private void render(TickEvent.RenderTickEvent event) {
        if (!done && editor != null && event.phase == TickEvent.Phase.END
                && Minecraft.getInstance().getOverlay() == null) frames++;
    }

    private void isolate(Minecraft mc) throws Exception {
        Path game = mc.gameDirectory.toPath().toRealPath();
        String configured = System.getProperty(ROOT_PROPERTY);
        if (configured == null || configured.isBlank() || !Path.of(configured).isAbsolute())
            throw new IllegalArgumentException("Missing or relative -D" + ROOT_PROPERTY);
        Path root = Path.of(configured).toRealPath();
        require(root.equals(game.getParent()) && game.getFileName().toString().matches("gui-check(?:-.+)?")
                && Files.isRegularFile(game.resolve("personal-plot-template.marker"), LinkOption.NOFOLLOW_LINKS),
                "Explicit isolated gui-check directory and marker");
        require(!Files.exists(game.resolve(OUTPUT), LinkOption.NOFOLLOW_LINKS), "Fresh output directory");
        Path images = game.resolve("screenshots");
        Files.createDirectories(images);
        require(images.toRealPath().equals(images), "Local screenshot directory");
        directory = game;
        require(Files.readAllLines(game.resolve("options.txt")).stream().filter(s -> s.startsWith("soundCategory_master:"))
                .toList().equals(List.of("soundCategory_master:0.0")), "Master volume muted");
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (++ticks > 6000) throw new AssertionError("Timed out waiting for screen or preview");
            if (mc.level != null || mc.getSingleplayerServer() != null || mc.getConnection() != null)
                throw new AssertionError("Expected disconnected title-screen client");
            if (mc.getOverlay() != null) return;
            if (directory == null) {
                if (!(mc.screen instanceof TitleScreen)) return;
                isolate(mc);
                var available = CampusPresetRegistry.creationDefinitions();
                require(available.size() == 1 && PARK.equals(available.get(0).id()), "Only Natural Woodland is available");
                parent = mc.screen;
                open(mc);
                return;
            }
            if (frames < 8) return;
            if (stage != 8 && mc.screen != editor) throw new AssertionError("Unexpected screen: " + mc.screen);
            switch (stage) {
                case 0 -> {
                    page(0);
                    require(button(editor, KEY + "custom_layout").visible && button(editor, parkKey()).visible,
                            "Custom plots and woodland visible together");
                    capture(mc, "presets");
                    click(editor, KEY + "custom_layout");
                }
                case 1 -> {
                    page(1);
                    capture(mc, "layout");
                    EditBox box = sizeBox();
                    press(editor, box);
                    require(editor.getFocused() == box, "Size field focused by mouse");
                    // Typing 12 commits the valid prefix 1 before rejecting the second digit.
                    replaceSize("1");
                    lastValid = (PlotSettings)read(editor, "validatedPreview");
                    require(lastValid.plotChunks() == 1 && read(editor, "invalidField") == null,
                            "Valid prefix updates the preview to one chunk");
                }
                case 2 -> {
                    checkPreviews(lastValid);
                    require(editor.charTyped('2', 0) && sizeBox().getValue().equals("12"), "Keyboard entered 12");
                    checkInvalidSize();
                }
                case 3 -> {
                    checkInvalidSize();
                    checkPreviews(lastValid);
                    capture(mc, "invalid");
                    click(editor, KEY + "page_roads");
                }
                case 4 -> {
                    page(2);
                    checkInvalidSize();
                    capture(mc, "roads");
                    mouse(editor, (int)read(editor, "editorX") + 8, (int)read(editor, "editorBottom") + 9);
                    page(1);
                    require(editor.getFocused() == sizeBox() && sizeBox().visible && sizeBox().getValue().equals("12"),
                            "Status click returns to the invalid field across pages");
                    replaceSize("7");
                    require(((PlotSettings)read(editor, "validatedPreview")).plotChunks() == 7,
                            "Replacing invalid input restores size 7");
                    require(editor.keyPressed(GLFW.GLFW_KEY_UP, 0, 0) && sizeBox().getValue().equals("8"),
                            "Up arrow advances size from 7 to 8");
                    require(((PlotSettings)read(editor, "validatedPreview")).plotChunks() == 8
                            && read(editor, "invalidField") == null && button(editor, KEY + "confirm").active
                            && button(editor, KEY + "share_presets").active, "Keyboard correction restores preview and actions");
                }
                case 5 -> {
                    lastValid = (PlotSettings)read(editor, "validatedPreview");
                    require(lastValid.plotChunks() == 8, "Recovered preview remains at 8 after rendering");
                    checkPreviews(lastValid);
                    capture(mc, "recovered");
                    click(editor, KEY + "page_materials");
                }
                case 6 -> {
                    page(3);
                    capture(mc, "materials");
                    click(editor, KEY + "page_height");
                }
                case 7 -> {
                    page(4);
                    capture(mc, "height");
                    click(editor, KEY + "share_presets");
                }
                case 8 -> {
                    require(mc.screen instanceof PlotPresetShareScreen && !button(mc.screen, "gtl_enhancedcore.plot_preset_share.import").active,
                            "Real sharing screen rejects empty import");
                    capture(mc, "share");
                    click(mc.screen, "gui.cancel");
                    require(mc.screen == editor && lastValid.equals(read(editor, "draft")),
                            "Cancel sharing preserves edited draft");
                    click(editor, KEY + "page_presets");
                }
                case 9 -> {
                    page(0);
                    click(editor, parkKey());
                }
                case 10 -> {
                    if ((boolean)read(editor, "presetLoading")) return;
                    require(!(boolean)read(editor, "presetLoadFailed"), "Woodland loaded");
                    page(1);
                    PlotSettings draft = (PlotSettings)read(editor, "draft");
                    require(draft.isCampus() && PARK.equals(draft.campusPresetId()), "Selected woodland draft");
                }
                case 11 -> {
                    Object cache = read(editor, "single");
                    if (read(cache, "rasterFailure") instanceof Throwable failure) throw new AssertionError(failure);
                    if (!read(editor, "draft").equals(read(cache, "previous")) || read(cache, "location") == null) return;
                    capture(mc, "woodland");
                    click(editor, "gui.cancel");
                    require(mc.screen == parent && submissions == 0, "Returned to title without submitting");
                    if (++sizeIndex < SIZES.length) open(mc);
                    else finish(mc);
                    return;
                }
                default -> throw new AssertionError("Unknown stage");
            }
            frames = 0;
            stage++;
        } catch (Throwable failure) {
            failures.add("sizeIndex=" + sizeIndex + " stage=" + stage + " " + failure);
            failure.printStackTrace();
            finish(mc);
        }
    }

    private void open(Minecraft mc) {
        int[] size = SIZES[sizeIndex];
        mc.options.guiScale().set(size[2]);
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), size[0], size[1]);
        GLFW.glfwPollEvents();
        mc.resizeDisplay();
        editor = new CreateWorldPlotScreen(parent, PlotSettings.defaults(), Component.translatable(KEY + "title"),
                Component.translatable(KEY + "confirm"), ignored -> submissions++);
        mc.setScreen(editor);
        stage = frames = 0;
    }

    private static String parkKey() { return CampusPresetRegistry.get(PARK).nameKey(); }
    private void page(int expected) throws Exception {
        require((int)read(editor, "page") == expected, "Editor page " + expected);
    }
    private void checkInvalidSize() throws Exception {
        require(!button(editor, KEY + "confirm").active, "Out-of-range size disables confirmation");
        require(!button(editor, KEY + "share_presets").active, "Out-of-range size disables sharing");
        Object invalid = read(editor, "invalidField");
        require(invalid != null && "size".equals(read(invalid, "key")), "Validation identifies the size field");
        PlotSettings shown = (PlotSettings)read(editor, "validatedPreview");
        require(lastValid.equals(shown), "Invalid input must preserve size " + lastValid.plotChunks()
                + " and all other preview settings (observed size " + shown.plotChunks() + ")");
    }
    private void checkPreviews(PlotSettings expected) throws Exception {
        for (String name : List.of("single", "four")) {
            Object cache = read(editor, name);
            require(expected.equals(read(cache, "previous")) && read(cache, "location") != null,
                    name + " preview texture matches size " + expected.plotChunks());
        }
    }
    private EditBox sizeBox() throws Exception {
        Map<?, ?> fields = (Map<?, ?>)read(editor, "fields");
        for (var entry : fields.entrySet()) {
            if ("size".equals(read(entry.getKey(), "key"))) return (EditBox)entry.getValue();
        }
        throw new AssertionError("Missing size field on layout page");
    }
    private void replaceSize(String value) throws Exception {
        int length = sizeBox().getValue().length();
        editor.keyPressed(GLFW.GLFW_KEY_END, 0, 0);
        for (int i = 0; i < length; i++) editor.keyPressed(GLFW.GLFW_KEY_BACKSPACE, 0, 0);
        for (char digit : value.toCharArray()) editor.charTyped(digit, 0);
        require(value.equals(sizeBox().getValue()), "Keyboard entered " + value);
    }
    private static AbstractWidget button(Screen screen, String key) {
        String text = Component.translatable(key).getString();
        if (text.equals(key)) throw new AssertionError("Untranslated: " + key);
        return screen.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                .filter(widget -> widget.getMessage().getString().equals(text)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing button " + key));
    }
    private static void click(Screen screen, String key) { press(screen, button(screen, key)); }
    private static void press(Screen screen, AbstractWidget widget) {
        if (!widget.visible || !widget.active) throw new AssertionError("Unavailable: " + widget.getMessage());
        mouse(screen, widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0);
    }
    private static void mouse(Screen screen, double x, double y) {
        if (!screen.mouseClicked(x, y, 0)) throw new AssertionError("Click missed at " + x + "," + y);
        screen.mouseReleased(x, y, 0);
    }
    private void capture(Minecraft mc, String name) throws Exception {
        int[] size = SIZES[sizeIndex];
        var window = mc.getWindow();
        int w = window.getGuiScaledWidth(), h = window.getGuiScaledHeight();
        require(window.getWidth() == size[0] && window.getHeight() == size[1] && window.getGuiScale() == size[2]
                && w == (size[0] + size[2] - 1) / size[2] && h == size[1] / size[2]
                && mc.screen.width == w && mc.screen.height == h, name + " viewport " + w + "x" + h);
        String file = "screenshots/" + name + "-" + size[0] + "x" + size[1] + ".png";
        Path target = directory.resolve(file);
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw new AssertionError("Existing screenshot " + file);
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(target); }
        screenshots.add(Map.of("file", file, "frames", frames, "logicalWidth", w, "logicalHeight", h, "guiScale", size[2]));
    }
    private static Object read(Object owner, String name) throws Exception {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
    private void require(boolean result, String text) {
        if (!result) throw new AssertionError(text);
        checks.add(text);
    }
    private void finish(Minecraft mc) {
        done = true;
        try {
            if (directory != null) Files.writeString(directory.resolve(OUTPUT), new GsonBuilder().setPrettyPrinting().create().toJson(
                    Map.of("status", failures.isEmpty() ? "PASS" : "FAIL", "checks", checks, "failures", failures,
                            "screenshots", screenshots, "scope", "Title-screen editor only. No world, server, clipboard or save.")),
                    StandardOpenOption.CREATE_NEW);
        } catch (Exception failure) { failure.printStackTrace(); }
        mc.stop();
    }
}
