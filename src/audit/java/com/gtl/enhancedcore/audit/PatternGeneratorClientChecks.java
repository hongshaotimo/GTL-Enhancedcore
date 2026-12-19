package com.gtl.enhancedcore.audit;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.PatternGeneratorNameSearch;
import com.gtl.enhancedcore.common.data.GTLEnhancedcoreItems;
import com.gtl.enhancedcore.common.gui.PatternGeneratorGhostWidget;
import com.gtl.enhancedcore.common.gui.PatternGeneratorWidget;
import com.gtl.enhancedcore.common.item.PatternGeneratorBehavior;
import com.gtl.enhancedcore.common.item.PatternGeneratorLayout;
import com.gtl.enhancedcore.common.item.PatternGeneratorSettings;
import com.lowdragmc.lowdraglib.gui.factory.HeldItemUIFactory;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIGuiContainer;
import com.lowdragmc.lowdraglib.gui.modular.WidgetUIAccess;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Actual OpenGL GUI with a disposable dummy player; never opens a player's world. */
@Mod.EventBusSubscriber(modid = "enhancedcore_audit", value = Dist.CLIENT)
public final class PatternGeneratorClientChecks {
    private static int phase, wait, checks, packets, lastAction;
    private static boolean done;
    private static Player player;
    private static ModularUI ui;
    private static PatternGeneratorWidget widget;
    private static CompletableFuture<Void> reload;
    private static Path fixture;
    private static void check(boolean value, String reason) {
        checks++;
        if (!value) throw new IllegalStateException(reason);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (done || !Boolean.getBoolean("gtl.enhancedcore.patternGeneratorAudit") || event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        mc.getToasts().clear();
        try {
            if (phase == 0) {
                if (mc.level == null || mc.player == null || ++wait < 30) return;
                fixture = Path.of(System.getProperty("gtl.enhancedcore.patternGeneratorFixture"));
                player = new Player(new TrackedDummyWorld(mc.level), BlockPos.ZERO, 0, new GameProfile(UUID.randomUUID(), "PatternGuiAudit")) {
                    @Override public boolean isSpectator() { return false; }
                    @Override public boolean isCreative() { return true; }
                };
                check(player.level().isClientSide, "Dummy player runs the real client-side controls");
                open(false);
                phase++; wait = 0;
                return;
            }
            if (reload != null && !reload.isDone()) return;
            if (++wait < 30) return;
            wait = 0;
            if (phase == 1) {
                screenshot("01-drag-machine.png");
                checkOrphanedQueues();
                open(true);
                check(ui.getWidth() == 310 && ui.getHeight() == 240, "Actual menu uses the intended GT layout dimensions");
                check(ui.getGuiTop() >= 0 && ui.getGuiLeft() >= 0 && ui.getGuiTop() + ui.getHeight() <= ui.getScreenHeight(), "Menu fits the actual scaled game window");
                check(ui.getSlotMap().size() == 36, "All real inventory slots are visible");
                var iron = PatternGeneratorNameSearch.find("铁锭");
                check(iron.items().get(BuiltInRegistries.ITEM.getId(Items.IRON_INGOT)), "Chinese material-name whitelist resolves iron ingot");
                var machine = (PatternGeneratorGhostWidget) ui.getFirstWidgetById("pattern_generator.machine");
                check(machine.getPhantomTargets(new ItemStack(Items.APPLE)).isEmpty(), "Machine slot rejects a non-machine JEI ingredient");
                var typed = mezz.jei.library.ingredients.TypedIngredient.createUnvalidated(mezz.jei.api.constants.VanillaTypes.ITEM_STACK, player.getInventory().getItem(9));
                var handler = new com.lowdragmc.lowdraglib.jei.ModularUIJeiHandler();
                var targets = handler.getTargetsTyped((ModularUIGuiContainer) mc.screen, typed, true);
                check(targets.size() == 1, "Machine slot accepts a machine JEI ingredient");
                int before = packets;
                targets.getFirst().accept(player.getInventory().getItem(9));
                check(packets > before && player.getInventory().getItem(9).getCount() == 1, "JEI ghost drop sends an action without consuming the inventory item");
            } else if (phase == 2) {
                screenshot("02-main-menu.png");
                click("pattern_generator.filters");
                check(group("filters").isVisible(), "Filter button opens the optional filter page");
                var ghost = (PatternGeneratorGhostWidget) ui.getFirstWidgetById("pattern_generator.input_black.0");
                int before = packets;
                var typedFluid = mezz.jei.library.ingredients.TypedIngredient.createUnvalidated(mezz.jei.api.forge.ForgeTypes.FLUID_STACK, new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000));
                ghost.getPhantomTargets(typedFluid).getFirst().accept(typedFluid);
                check(packets > before, "Fluid ghost drop emits its server action");
                var typed = mezz.jei.library.ingredients.TypedIngredient.createUnvalidated(
                        mezz.jei.api.constants.VanillaTypes.ITEM_STACK, new ItemStack(Items.IRON_INGOT));
                for (String group : java.util.List.of("input_include", "output_include", "input_black", "output_black")) {
                    for (int index = 0; index < PatternGeneratorSettings.FILTER_SLOTS; index++) {
                        String id = "pattern_generator." + group + "." + index;
                        var slot = (PatternGeneratorGhostWidget) ui.getFirstWidgetById(java.util.regex.Pattern.quote(id));
                        check(slot != null && slot.getPhantomTargets(typed).size() == 1
                                && slot.getPhantomTargets(typedFluid).size() == 1, "JEI item and fluid targets: " + id);
                    }
                }
            } else if (phase == 3) {
                screenshot("03-item-fluid-filters.png");
                checkFooterLayout("filters");
                var show = PatternGeneratorWidget.class.getDeclaredMethod("show", WidgetGroup.class);
                show.setAccessible(true); show.invoke(widget, group("main"));
                click("pattern_generator.circuit");
                check(group("circuits").isVisible(), "Circuit button opens the 1-32 grid");
            } else if (phase == 4) {
                screenshot("04-circuit-1-32.png");
                show("previews");
                var cells = group("grid").widgets;
                check(cells.size() == 45, "Default preview actually constructs 3 columns of 15 cells");
                check(!group("inventory").isVisible(), "Preview page does not overlap the player's inventory");
            } else if (phase == 5) {
                screenshot("05-preview-three-columns.png");
                var packet = new FriendlyByteBuf(Unpooled.wrappedBuffer(Files.readAllBytes(fixture.resolve("pattern-generator-state-ten-columns.bin"))));
                try { widget.readUpdateInfo(100, packet); check(packet.readableBytes() == 0, "Ten-column preview consumes the actual server packet"); }
                finally { packet.release(); }
                check(group("grid").widgets.size() == 150, "Ten columns render all 150 real recipe cells");
            } else if (phase == 6) {
                screenshot("06-preview-ten-columns.png");
                var grid = (com.lowdragmc.lowdraglib.gui.widget.DraggableScrollableWidgetGroup) group("grid");
                boolean scrolled = true;
                for (int step = 0; step < 16; step++) scrolled &= grid.mouseWheelMove(grid.getPosition().x + 5, grid.getPosition().y + 5, -1);
                check(scrolled, "Mouse wheel scrolls the real preview viewport");
                check(grid.widgets.get(14).isVisible() && !grid.widgets.getFirst().isVisible(), "The fifteenth row is reachable without covering the header/footer");
                var nextField = PatternGeneratorWidget.class.getDeclaredField("nextButton"); nextField.setAccessible(true);
                var nextButton = (Widget) nextField.get(widget);
                var nextPos = nextButton.getPosition(); var nextSize = nextButton.getSize();
                int beforeClick = packets;
                var lastRow = grid.widgets.get(14);
                var visible = lastRow.getPosition();
                double x = visible.x + lastRow.getSize().width / 2.0;
                int offset = grid.getScrollYOffset();
                for (double y : new double[]{grid.getPosition().y - 0.5, grid.getPosition().y + grid.getSize().height}) {
                    check(!grid.isMouseOverElement(x, y) && grid.getHoverElement(x, y) == null,
                            "Rows clipped at either preview edge cannot capture tooltips");
                    check(!grid.mouseWheelMove(x, y, 1) && grid.getScrollYOffset() == offset
                                    && !grid.mouseClicked(x, y, 0) && packets == beforeClick,
                            "Clipped rows cannot scroll or send any recipe action");
                }
                check(!widget.mouseClicked(nextPos.x + nextSize.width, nextPos.y + nextSize.height / 2.0, 0)
                                && packets == beforeClick,
                        "A click exactly beyond the next-page button's right edge is outside its hitbox");
                check(widget.mouseClicked(nextPos.x + nextSize.width / 2.0, nextPos.y + nextSize.height / 2.0, 0),
                        "Root GUI dispatch accepts the visible next-page button after scrolling to the bottom");
                check(packets == beforeClick + 1 && lastAction == 105,
                        "Bottom-of-list page-button click emits only PAGE, never the recipe SELECT action");
                // The isolated sink records PAGE without applying an update. The current
                // visible recipe must still receive one and only one SELECT.
                double y = visible.y + lastRow.getSize().height / 2.0;
                check(grid.getHoverElement(x, y) != null && widget.mouseClicked(x, y, 0)
                                && packets == beforeClick + 2 && lastAction == 106,
                        "Visible last-row click after scrolling emits exactly one SELECT");
            } else if (phase == 7) {
                screenshot("07-preview-last-row.png");
                checkFooterLayout("previews");
                var requested = PatternGeneratorWidget.class.getDeclaredField("saveRequested"); requested.setAccessible(true); requested.set(widget, true);
                var packet = new FriendlyByteBuf(Unpooled.wrappedBuffer(Files.readAllBytes(fixture.resolve("pattern-generator-preset-file.bin"))));
                try { widget.readUpdateInfo(120, packet); check(packet.readableBytes() == 0, "Local save consumes the actual server export packet"); }
                finally { packet.release(); }
                check(!com.gtl.enhancedcore.client.PatternGeneratorPresets.list().presets().isEmpty(), "Server-exported preset is saved in the isolated client's local directory");
                show("main"); click("pattern_generator.presets");
                var rows = group("presetList").widgets;
                check(!rows.isEmpty(), "Preset submenu lists local/shared presets");
                var first = rows.getFirst();
                check(dispatch(first.getPosition().x + 4, first.getPosition().y + 4)
                                && value("chosenPreset") != null, "Root dispatch selects a visible preset");
                var preview = new FriendlyByteBuf(Unpooled.wrappedBuffer(Files.readAllBytes(fixture.resolve("pattern-generator-preset-preview.bin"))));
                var delivered = new FriendlyByteBuf(Unpooled.buffer());
                try {
                    preview.readVarInt(); delivered.writeVarInt((int) value("presetRequest")); delivered.writeBytes(preview);
                    widget.readUpdateInfo(121, delivered);
                    check(delivered.readableBytes() == 0 && (int) value("inspectedAvailable") == 2, "Preset submenu renders an actual server response");
                } finally { preview.release(); delivered.release(); }
            } else if (phase == 8) {
                screenshot("08-shared-preset.png");
                checkFooterLayout("presets");
                show("main"); click("pattern_generator.save_preset");
            } else if (phase == 9) {
                screenshot("09-save-preset.png");
                mc.getLanguageManager().setSelected("en_us"); mc.options.languageCode = "en_us";
                reload = mc.reloadResourcePacks();
            } else if (phase == 10) {
                reload.join(); reload = null;
                open(true);
                var iron = PatternGeneratorNameSearch.find("iron ingot");
                check(iron.items().get(BuiltInRegistries.ITEM.getId(Items.IRON_INGOT)), "English material-name search rebuilds after language reload");
            } else if (phase == 11) {
                screenshot("10-english-main.png");
                click("pattern_generator.open_preview");
                check(group("previews").isVisible(), "Regular preview remains accessible through the root menu");
            } else if (phase == 12) {
                screenshot("11-english-preview.png");
                checkFooterLayout();
                GTLEnhancedcore.LOGGER.info("[PATTERN_GUI_CLIENT] COMPLETE checks={} emitted_actions={} screenshots=11 no_player_world=true typed_jei=true", checks, packets);
                done = true;
                mc.stop();
            }
            phase++;
        } catch (Throwable error) {
            done = true;
            GTLEnhancedcore.LOGGER.error("[PATTERN_GUI_CLIENT] FAIL phase=" + phase, error);
            mc.stop();
        }
    }

    /** Synthetic empty-machine STATE packets, routed through a real menu and its client action sink. */
    private static void checkOrphanedQueues() throws Exception {
        var preview = ui.getFirstWidgetById("pattern_generator.open_preview");
        var cancel = ui.getFirstWidgetById("pattern_generator.cancel_pending");
        check(!preview.isActive() && !cancel.isVisible(), "Empty machine without work has no preview or cancel action");
        for (boolean transfer : new boolean[]{false, true}) {
            int before = packets;
            queueState(transfer ? 0 : 3, transfer ? 7 : 0);
            check(!ui.getFirstWidgetById("pattern_generator.machine").isActive()
                            && !ui.getFirstWidgetById("pattern_generator.fill").isActive(),
                    "Orphaned queue locks setup and cannot start a transfer");
            click("pattern_generator.open_preview");
            check(group("previews").isVisible() && cancel.isVisible() && cancel.isActive(),
                    "Main preview exposes cancellation even if the machine type is gone");
            for (String field : new String[]{"generationButton", "fillButton"}) {
                Widget action = (Widget) value(field);
                check(!action.isActive(), "Reviewing an orphaned queue must not enable " + field);
                var pos = action.getPosition(); var size = action.getSize();
                dispatch(pos.x + size.width / 2.0, pos.y + size.height / 2.0);
            }
            check(packets == before, "Opening or inspecting orphaned work is local and non-destructive");
            click("pattern_generator.cancel_pending");
            check(packets == before + 1 && lastAction == 109, "Only the explicit cancel click sends CANCEL");
            queueState(0, 0);
            check(!preview.isActive() && !cancel.isVisible() && !cancel.isActive()
                            && ui.getFirstWidgetById("pattern_generator.machine").isActive(),
                    "Cleared state unlocks the machine and hides stale queue controls");
            show("main");
        }
    }

    private static void queueState(int pending, int transfers) {
        var packet = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var tag = new PatternGeneratorSettings().write();
            tag.putInt("transferCount", transfers);
            packet.writeNbt(tag);
            packet.writeVarInt(1); packet.writeVarInt(0); packet.writeVarInt(0); packet.writeVarInt(0);
            packet.writeVarInt(pending); packet.writeVarInt(0); packet.writeBoolean(false); packet.writeBoolean(true);
            packet.writeVarInt(0); packet.writeComponent(Component.empty());
            packet.writeVarInt(0); packet.writeVarInt(0);
            widget.readUpdateInfo(100, packet);
            check(packet.readableBytes() == 0, "Empty-machine state consumed exactly");
        } finally { packet.release(); }
    }

    private static WidgetGroup group(String name) throws Exception {
        return (WidgetGroup) value(name);
    }

    private static Object value(String name) throws Exception {
        Field field = PatternGeneratorWidget.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(widget);
    }

    private static void show(String name) throws Exception {
        var method = PatternGeneratorWidget.class.getDeclaredMethod("show", WidgetGroup.class); method.setAccessible(true);
        method.invoke(widget, group(name));
    }

    private static void open(boolean configured) throws Exception {
        var tool = GTLEnhancedcoreItems.PATTERN_GENERATOR.asStack();
        if (configured) tool.getOrCreateTag().put(PatternGeneratorSettings.TAG,
                NbtIo.read(fixture.resolve("pattern-generator-settings.nbt").toFile()));
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        if (configured) player.getInventory().setItem(9, ItemStack.of(tool.getTag().getCompound(PatternGeneratorSettings.TAG).getCompound("machine")));
        var holder = new HeldItemUIFactory.HeldItemHolder(player, InteractionHand.MAIN_HAND);
        ui = PatternGeneratorBehavior.INSTANCE.createUI(holder, player);
        ui.initWidgets();
        widget = (PatternGeneratorWidget) ui.getFirstWidgetById("pattern_generator");
        if (configured) {
            var buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(Files.readAllBytes(fixture.resolve("pattern-generator-state-only.bin"))));
            try { widget.readUpdateInfo(100, buffer); check(buffer.readableBytes() == 0, "Client consumes the real server's complete state packet"); }
            finally { buffer.release(); }
        }
        Minecraft.getInstance().setScreen(new ModularUIGuiContainer(ui, 1));
        widget.setUiAccess(new WidgetUIAccess() {
            @Override public boolean attemptMergeStack(ItemStack stack, boolean a, boolean b) { return false; }
            @Override public void writeClientAction(Widget source, int id, Consumer<FriendlyByteBuf> writer) {
                var buffer = new FriendlyByteBuf(Unpooled.buffer());
                try { writer.accept(buffer); check(buffer.readableBytes() > 0 || id >= 101, "Client action has a payload or a known root action"); packets++; lastAction = id; }
                finally { buffer.release(); }
            }
            @Override public void writeUpdateInfo(Widget source, int id, Consumer<FriendlyByteBuf> writer) {}
        });
    }

    /**
     * Exercise the real screen, not a detached LDLib widget. Keep the action sink isolated:
     * none of these test clicks may send a recipe change to the player's server.
     */
    private static boolean dispatch(double x, double y) {
        return dispatch(x, y, false);
    }

    private static boolean dispatch(double x, double y, boolean outsideCorner) {
        var mc = Minecraft.getInstance();
        check(mc.screen instanceof ModularUIGuiContainer, "A real LDLib screen is open");
        var screen = (ModularUIGuiContainer) mc.screen;
        check(screen.modularUI == ui && mc.getOverlay() == null, "No other menu covers the intended screen");
        screen.mouseMoved(x, y);
        screen.afterMouseAction();
        boolean down = ForgeHooksClient.onScreenMouseClickedPre(screen, x, y, 0);
        boolean handled = false;
        if (!down) {
            handled = screen.mouseClicked(x, y, 0);
            ForgeHooksClient.onScreenMouseClickedPost(screen, x, y, 0, handled);
        }
        check(mc.screen == screen, "The held-item UI stayed open between press and release");
        boolean up = ForgeHooksClient.onScreenMouseReleasedPre(screen, x, y, 0);
        if (!up) {
            boolean released = screen.mouseReleased(x, y, 0);
            ForgeHooksClient.onScreenMouseReleasedPost(screen, x, y, 0, released);
        }
        check((outsideCorner ? down == up : !down && !up) && mc.screen == screen, "Correct press/release ownership");
        return handled;
    }

    private static void click(String id) {
        var button = ui.getFirstWidgetById(id);
        check(button != null && button.isActive(), "Required GUI button is available: " + id);
        var pos = button.getPosition(); var size = button.getSize();
        check(dispatch(pos.x + size.width / 2.0, pos.y + size.height / 2.0),
                "Root dispatch reaches the visible control: " + id);
    }

    private static void checkFooterLayout() throws Exception {
        checkFooterLayout("previews");
    }

    private static void checkFooterLayout(String name) throws Exception {
        check(group(name).isVisible() && group(name).isActive(), name + " is the active page");
        var buttons = group(name).widgets.stream().filter(ButtonWidget.class::isInstance)
                .filter(w -> w.getSelfPositionY() == PatternGeneratorLayout.FOOTER_Y).toList();
        check(buttons.size() == 2, name + " has exactly two footer buttons");
        for (int i = 0; i < 2; i++) {
            var button = buttons.get(i);
            boolean preset = name.equals("presets");
            int x = i == 0 ? 10 : preset ? 146 : 160, width = preset ? (i == 0 ? 126 : 154) : 140;
            var expected = PatternGeneratorLayout.footer(x, width, ui.getGuiLeft(), ui.getGuiTop(),
                    ui.getScreenWidth(), ui.getScreenHeight());
            check(button.isVisible() && button.isActive() && button.getSelfPositionX() == expected.x()
                    && button.getSizeWidth() == expected.width(), name + " real hit box uses current screen geometry");
            if (ui.getScreenWidth() == 320 && ui.getScreenHeight() == 240)
                check(button.getPositionX() >= 49 && button.getPositionX() + button.getSizeWidth() <= 293,
                        name + " keeps both JEI corner regions free");
            var caption = button.getClass().getDeclaredMethod("captionText");
            caption.setAccessible(true);
            String visible = (String) caption.invoke(button);
            check(!visible.isBlank() && Minecraft.getInstance().font.width(visible) <= button.getSizeWidth() - 6,
                    name + " label fits at native font size: " + visible);
            double left = button.getPositionX(), right = left + button.getSizeWidth();
            double midY = button.getPositionY() + button.getSizeHeight() / 2.0;
            for (double testX : new double[]{left, (left + right) / 2, right - 0.25}) {
                check(ui.mainGroup.getHoverElement(testX, midY) == button, name + " footer owns all inside points");
            }
            int before = packets;
            for (double testX : new double[]{left - 0.25, right}) {
                check(!button.isMouseOverElement(testX, midY) && ui.mainGroup.getHoverElement(testX, midY) != button,
                        name + " half-open hit box");
                dispatch(testX, midY);
                check(packets == before && group(name).isVisible(), name + " outside click has no recipe action");
            }
        }
        // Retain the same inventory identities and NBT while recording only client action IDs.
        var snapshot = player.getInventory().save(new net.minecraft.nbt.ListTag());
        switch (name) {
            case "filters" -> {
                action(buttons.getFirst(), 104);
                action(buttons.getLast(), 0);
                check(group("previews").isVisible(), "View matches reaches previews");
            }
            case "previews" -> {
                var generate = buttons.getFirst();
                if (ui.getScreenWidth() == 320 && ui.getScreenHeight() == 240) {
                    int before = packets;
                    double y = generate.getPositionY() + 9;
                    check(!generate.isMouseOverElement(40, y), "Old Generate area has no button target");
                    dispatch(40, y, true);
                    check(packets == before && group("previews").isVisible(), "Old corner cannot generate");
                }
                action(generate, 108);
                action(buttons.getLast(), 110);
            }
            case "presets" -> {
                action(buttons.getLast(), 114);
                check(group("previews").isVisible(), "Apply reaches previews");
                show("presets");
                action(buttons.getFirst(), 0);
                check(value("chosenPreset") == null && !group("presetList").widgets.isEmpty(), "Refresh relists presets");
            }
            default -> throw new AssertionError(name);
        }
        check(snapshot.equals(player.getInventory().save(new net.minecraft.nbt.ListTag())), "Action sink preserves inventory");
    }

    private static void action(Widget button, int action) {
        int before = packets;
        double left = button.getPositionX(), width = button.getSizeWidth();
        double y = button.getPositionY() + button.getSizeHeight() / 2.0;
        double[] points = action == 108 || action == 110
                ? new double[]{left, left + width / 2, left + width - 0.25}
                : new double[]{left + width / 2};
        for (double x : points) {
            check(dispatch(x, y), "Root accepted footer action " + action);
            check(action == 0 ? packets == before : packets == ++before && lastAction == action,
                    "No duplicate, missing or substituted action: " + action);
        }
    }

    private static void screenshot(String name) {
        var mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(),
                message -> GTLEnhancedcore.LOGGER.info("[PATTERN_GUI_CLIENT] SCREENSHOT {} {}", name, message.getString()));
    }
}
