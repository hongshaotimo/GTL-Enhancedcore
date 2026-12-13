package com.gtl.enhancedcore.audit;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.IPartItem;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEFluidKey;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.me.common.RepoSlot;
import appeng.parts.AEBasePart;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.client.gui.ChangelogScreen;
import com.gtl.enhancedcore.common.machine.storage.CreativeFluidAvailability;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessAeNetworkRuntime;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessNetworkCoreBlockEntity;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = "enhancedcore_audit", value = Dist.CLIENT)
public final class CreativeTankClientCheck {
    private static final int[][] VIEWS = {{960, 600, 2}, {1280, 720, 3}, {640, 480, 2}};
    private static final AEFluidKey WATER = AEFluidKey.of(Fluids.WATER);
    private static BlockPos core, tank;
    private static AEBasePart terminal;
    private static boolean bound;
    private static volatile int stage;
    private static volatile Throwable failure;
    private static int ticks, frames, view;

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (!Boolean.getBoolean("gtl.enhancedcore.creativeTankCheck") || event.phase != TickEvent.Phase.END || stage == 7) return;
        var mc = Minecraft.getInstance();
        var dir = mc.gameDirectory.toPath();
        if (!Files.isRegularFile(dir.resolve("creative-tank.marker"))) return;
        try {
            if (failure != null) throw new AssertionError(failure);
            if (++ticks > 2000) throw new AssertionError("Timed out at stage " + stage);
            if (mc.getOverlay() != null) return;
            if (stage == 0) {
                if (mc.screen instanceof ChangelogScreen) { mc.screen.onClose(); return; }
                if (!(mc.screen instanceof TitleScreen)) return;
                stage = 1;
                mc.createWorldOpenFlows().createFreshLevel("creative-tank", new LevelSettings("Creative tank", GameType.CREATIVE,
                                false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(42, false, false), registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            } else if (stage == 1 && mc.player != null && mc.screen == null && mc.getSingleplayerServer() != null) {
                stage = 2;
                onServer(mc, CreativeTankClientCheck::place);
            } else if (stage == 3 && ticks % 10 == 0) {
                onServer(mc, CreativeTankClientCheck::bindAndOpen);
            } else if (stage == 4 && mc.screen instanceof MEStorageScreen<?> screen
                    && ((CreativeFluidAvailability) screen.getMenu()).enhancedcore$hasCreativeFluids()
                    && screen.getMenu().slots.stream().anyMatch(slot -> slot instanceof RepoSlot repo
                            && repo.getEntry() != null && repo.getEntry().getWhat() instanceof AEFluidKey)) {
                if (++frames < 10) return;
                try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    image.writeToFile(dir.resolve("creative-tank-" + VIEWS[view][0] + ".png"));
                }
                if (++view == VIEWS.length) {
                    stage = 5;
                    onServer(mc, player -> {
                        player.setItemInHand(InteractionHand.MAIN_HAND, bindingTool());
                        player.setShiftKeyDown(true);
                        WirelessAeNetworkRuntime.unbindWithTool(player, tank);
                        player.setShiftKeyDown(false);
                        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    });
                } else {
                    frames = 0;
                    var size = VIEWS[view];
                    mc.options.guiScale().set(size[2]);
                    GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), size[0], size[1]);
                    GLFW.glfwPollEvents();
                    mc.resizeDisplay();
                }
            } else if (stage == 5 && mc.screen instanceof MEStorageScreen<?> screen
                    && !((CreativeFluidAvailability) screen.getMenu()).enhancedcore$hasCreativeFluids()) {
                stage = 7;
                Files.writeString(dir.resolve("creative-tank-check.json"), "{\"status\":\"PASS\"}");
                mc.stop();
            }
        } catch (Exception | AssertionError error) {
            stage = 7;
            error.printStackTrace();
            mc.stop();
        }
    }

    private static void onServer(Minecraft mc, java.util.function.Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            try { action.accept(server.getPlayerList().getPlayers().getFirst()); }
            catch (Throwable error) { failure = error; }
        });
    }

    private static void place(ServerPlayer player) {
        var level = player.serverLevel();
        core = player.blockPosition().above(4);
        tank = core.offset(4, 0, 4);
        level.setBlockAndUpdate(core, block("gtlcore:wireless_network_core"));
        level.setBlockAndUpdate(tank, block("gtceu:creative_tank"));
        var wireless = (WirelessNetworkCoreBlockEntity) level.getBlockEntity(core);
        wireless.setOwner(player);
        var cable = core.relative(wireless.getConnectionSide());
        var side = cable.relative(Direction.EAST).equals(core) ? Direction.WEST : Direction.EAST;
        level.setBlockAndUpdate(cable.relative(side), block("ae2:creative_energy_cell"));
        PartHelper.setPart(level, cable, null, player, part("ae2:fluix_glass_cable"));
        var face = Direction.NORTH;
        if (cable.relative(face).equals(core)) face = Direction.SOUTH;
        terminal = (AEBasePart) PartHelper.setPart(level, cable, face, player, part("ae2:terminal"));
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(cable.getX() + .5, cable.getY() - 2, cable.getZ() + .5);
        stage = 3;
    }

    private static void bindAndOpen(ServerPlayer player) {
        if (stage != 3 || !terminal.isActive()) return;
        var level = player.serverLevel();
        if (!WirelessAeNetworkRuntime.canBindAsWirelessTarget(level, tank)) return;
        var node = ((IActionHost) MetaMachine.getMachine(level, tank)).getActionableNode();
        var grid = terminal.getActionableNode().getGrid();
        var inventory = grid.getStorageService().getInventory();
        var source = IActionSource.ofPlayer(player);
        if (!bound) {
            if (inventory.extract(WATER, 1000, Actionable.SIMULATE, source) != 0) throw new AssertionError("Supply before binding");
            var tool = bindingTool();
            player.setItemInHand(InteractionHand.MAIN_HAND, tool);
            player.setShiftKeyDown(true);
            useTool(player, tool, core);
            player.setShiftKeyDown(false);
            useTool(player, tool, tank);
            if (node.getGrid() != terminal.getActionableNode().getGrid()) throw new AssertionError("Binding did not join the terminal grid");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            bound = true;
            return; // Let AE finish booting the merged grid before querying the powered mount.
        }
        if (!node.isOnline()) return;
        long simulated = inventory.extract(WATER, Long.MAX_VALUE, Actionable.SIMULATE, source);
        long extracted = inventory.extract(WATER, 4567, Actionable.MODULATE, source);
        long inserted = inventory.insert(WATER, 1000, Actionable.SIMULATE, source);
        long published = inventory.getAvailableStacks().get(WATER);
        if (simulated != Long.MAX_VALUE || extracted != 4567 || inserted != 0 || published <= 0) {
            throw new AssertionError("Unexpected virtual fluid storage: " + simulated + "/" + extracted + "/" + inserted + "/" + published
                    + " mount=" + ((CreativeFluidAvailability) inventory).enhancedcore$hasCreativeFluids());
        }
        terminal.onActivate(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
        stage = 4;
    }

    private static ItemStack bindingTool() {
        return new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("gtlcore:wireless_network_binding_tool")));
    }

    private static void useTool(ServerPlayer player, ItemStack tool, BlockPos pos) {
        tool.getItem().onItemUseFirst(tool, new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
    }

    private static net.minecraft.world.level.block.state.BlockState block(String id) {
        return ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id)).defaultBlockState();
    }

    private static IPartItem<?> part(String id) {
        return (IPartItem<?>) ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
    }
}
