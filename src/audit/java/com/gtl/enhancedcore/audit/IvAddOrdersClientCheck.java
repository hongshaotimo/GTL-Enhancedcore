package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.gui.fancy.FancyMachineUIWidget;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.client.gui.ChangelogScreen;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ExoticChemicalComplex;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIGuiContainer;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Open the formed ADD complex and select its new order tab through the normal menu. */
@Mod.EventBusSubscriber(modid = "enhancedcore_audit", value = Dist.CLIENT)
public final class IvAddOrdersClientCheck {
    private static final BlockPos EXOTIC = new BlockPos(160, 120, 60);
    private static final int[][] VIEWS = {{960, 600, 2}, {1280, 720, 3}, {640, 480, 2}};
    private static int stage, ticks, frames, view;

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (!Boolean.getBoolean("gtl.enhancedcore.ivAddOrdersClient") || event.phase != TickEvent.Phase.END || stage == 5) return;
        var mc = Minecraft.getInstance();
        var directory = mc.gameDirectory.toPath();
        if (!Files.isRegularFile(directory.resolve("iv-add-orders.marker"))) return;
        try {
            if (++ticks > 2400) throw new AssertionError("Timed out at stage " + stage);
            if (mc.getOverlay() != null) return;
            if (stage == 0) {
                if (mc.screen instanceof ChangelogScreen) { mc.screen.onClose(); return; }
                if (!(mc.screen instanceof TitleScreen)) return;
                stage = 1;
                mc.createWorldOpenFlows().createFreshLevel("iv-orders", new LevelSettings("IV orders", GameType.CREATIVE,
                                false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(42, false, false), registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            } else if (stage == 1 && mc.level != null && mc.player != null && mc.screen == null && mc.getSingleplayerServer() != null) {
                stage = 2;
                var server = mc.getSingleplayerServer();
                server.execute(() -> {
                    IvAddOrdersFixture.setup(server.overworld());
                    var player = server.getPlayerList().getPlayers().getFirst();
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    var front = IvAddOrdersFixture.exotic.getFrontFacing();
                    player.teleportTo(EXOTIC.getX() + .5 + front.getStepX() * 3, EXOTIC.getY(), EXOTIC.getZ() + .5 + front.getStepZ() * 3);
                });
            } else if (stage == 2 && mc.screen == null && MetaMachine.getMachine(mc.level, EXOTIC) instanceof ExoticChemicalComplex host
                    && IvMachineScope.crossRecipeEnabled(host)) {
                stage = 3;
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(EXOTIC), host.getFrontFacing(), EXOTIC, false));
            } else if (stage >= 3 && mc.screen instanceof ModularUIGuiContainer menu) {
                var widget = menu.modularUI.getFlatWidgetCollection().stream().filter(FancyMachineUIWidget.class::isInstance)
                        .map(FancyMachineUIWidget.class::cast).findFirst().orElseThrow();
                var tabs = widget.getSideTabsWidget();
                if (stage == 3) {
                    if (!(widget.getCurrentPage() instanceof ExoticChemicalComplex)) throw new AssertionError("The ADD main page is missing");
                    var orders = tabs.getSubTabs().stream().filter(tab -> tab.getTitle().getContents() instanceof TranslatableContents text
                            && text.getKey().equals("gtl_enhancedcore.gui.iv_exotic_tab")).findFirst().orElseThrow();
                    var pos = tabs.getPosition();
                    int row = tabs.getSubTabs().indexOf(orders) + 1;
                    stage = 4;
                    menu.mouseClicked(pos.x + 12, pos.y + 20 + row * 24, 0);
                    if (widget.getCurrentPage() != orders) throw new AssertionError("The order tab did not open");
                } else if (++frames >= 12) {
                    var ui = menu.modularUI;
                    var dim = VIEWS[view];
                    if (mc.getWindow().getGuiScaledWidth() != (dim[0] + dim[2] - 1) / dim[2]
                            || mc.getWindow().getGuiScaledHeight() != (dim[1] + dim[2] - 1) / dim[2]
                            || ui.getGuiTop() < 0 || ui.getGuiLeft() < 0 || ui.getGuiTop() + ui.getHeight() > ui.getScreenHeight())
                        throw new AssertionError("Unexpected dimensions at " + dim[0] + "x" + dim[1]);
                    try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                        image.writeToFile(directory.resolve("exotic-orders-" + dim[0] + ".png"));
                    }
                    if (++view == VIEWS.length) {
                        stage = 5;
                        System.out.println("[IV_ADD_GUI] PASS ADD main page and order tab");
                        mc.stop();
                    } else {
                        frames = 0;
                        dim = VIEWS[view];
                        mc.options.guiScale().set(dim[2]);
                        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), dim[0], dim[1]);
                        GLFW.glfwPollEvents();
                        mc.resizeDisplay();
                    }
                }
            }
        } catch (Exception | AssertionError failure) {
            stage = 5;
            System.err.println("[IV_ADD_GUI] FAIL " + failure);
            failure.printStackTrace();
            mc.stop();
        }
    }
}
