package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.gui.ChangelogScreen;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.machine.NeutronControlFactoryMachine;
import com.gtl.enhancedcore.common.machine.hatch.NeutronArrayHatchMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIGuiContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

@Mod("enhancedcore_audit")
public final class NeutronArrayClientChecks {
    private static final int[] LIMITS = {8192, 12288, 20480, 36864};
    private Path root;
    private volatile BlockPos hatch;
    private NeutronControlFactoryMachine factory;
    private volatile Throwable failure;
    private volatile int completed;
    private int supplied, stage, ticks, delay;
    private boolean done;

    public NeutronArrayClientChecks() {
        if (Boolean.getBoolean("gtl.neutronArray.audit")) {
            MinecraftForge.EVENT_BUS.addListener(this::server);
            MinecraftForge.EVENT_BUS.addListener(this::client);
        }
    }

    private void server(TickEvent.ServerTickEvent tick) {
        if (tick.phase != TickEvent.Phase.END || failure != null || completed == 4) return;
        var server = tick.getServer();
        var player = server.getPlayerList().getPlayers().stream().findFirst().orElse(null);
        if (player == null) return;
        var world = server.overworld();
        try {
            require(++ticks <= 1200, "Fixture stalled at upgrade " + completed);
            if (factory == null) {
                require(server.getRecipeManager().getAllRecipesFor(com.gregtechceu.gtceu.common.data.GTRecipeTypes.ASSEMBLER_RECIPES).stream().anyMatch(recipe -> recipe.getId().getPath().endsWith("/equipment/neutron_array_hatch")), "Missing assembler recipe");
                world.setDayTime(6000);
                var blocks = GTLEnhancedcoreMachines.getNeutronControlFactory().getMatchingShapes().getFirst().getBlocks();
                var origin = new BlockPos(0, 80, 0);
                for (int x = 0; x < blocks.length; x++) for (int y = 0; y < blocks[x].length; y++) for (int z = 0; z < blocks[x][y].length; z++) {
                    var info = blocks[x][y][z];
                    if (info == null || info.getBlockState().isAir()) continue;
                    var pos = origin.offset(x, y, z);
                    world.setBlockAndUpdate(pos, info.getBlockState());
                    var machine = MetaMachine.getMachine(world, pos);
                    if (machine != null && info.getBlockEntity(pos) instanceof IMachineBlockEntity template) {
                        machine.setFrontFacing(template.getMetaMachine().getFrontFacing());
                    }
                    if (machine instanceof NeutronControlFactoryMachine found) factory = found;
                }
                require(factory != null, "Controller absent from preview shape");
                factory.setWorkingEnabled(false);
                return;
            }
            if (!factory.isFormed()) return;
            if (hatch == null) {
                require(factory.parallelLimit() == 4096, "Base parallel");
                var block = GTLEnhancedcoreMachines.getNeutronArrayHatch().getBlock();
                require(factory.getPattern().checkPatternAt(factory.getMultiblockState(), true), "Native pattern match");
                Map<BlockPos, TraceabilityPredicate> positions = factory.getMultiblockState().getMatchContext().get("predicates");
                hatch = positions.entrySet().stream().filter(e -> !world.getBlockState(e.getKey()).hasBlockEntity())
                        .filter(e -> {
                            var options = new ArrayList<>(e.getValue().common);
                            options.addAll(e.getValue().limited);
                            return options.stream().filter(p -> p.candidates != null).flatMap(p -> Arrays.stream(p.candidates.get()))
                                    .anyMatch(candidate -> candidate.getBlockState().is(block));
                        }).map(Map.Entry::getKey).min(Comparator.comparingDouble(p -> p.distSqr(factory.getPos()))).orElseThrow();
                world.setBlockAndUpdate(hatch, block.defaultBlockState());
                MetaMachine.getMachine(world, hatch).setFrontFacing(Direction.NORTH);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.teleportTo(world, hatch.getX() + 0.5, hatch.getY() - 1, hatch.getZ() - 2.1, Set.of(), 0, 0);
                return;
            }
            if (!factory.getParts().contains(MetaMachine.getMachine(world, hatch))) return;
            if (factory.parallelLimit() == LIMITS[completed]) {
                if (completed == 3) {
                    var machine = (NeutronArrayHatchMachine) MetaMachine.getMachine(world, hatch);
                    var stack = GTLEnhancedcoreMachines.getNeutronArrayHatch().asStack();
                    machine.saveToItem(stack.getOrCreateTag());
                    require(stack.getTag().getInt("NeutronArrayLevel") == 4, "Item did not save the final upgrade");
                }
                completed++;
            }
            if (completed == 0 || completed == 4 || supplied == completed) return;
            List<ItemStack> cost = switch (completed) {
                case 1 -> List.of(GTItems.FIELD_GENERATOR_LuV.asStack(2), GTItems.EMITTER_LuV.asStack(4));
                case 2 -> List.of(GTItems.FIELD_GENERATOR_UV.asStack(2), GTItems.EMITTER_UV.asStack(4));
                default -> List.of(GTItems.FIELD_GENERATOR_UHV.asStack(2), GTItems.EMITTER_UHV.asStack(4));
            };
            player.getInventory().setItem(9, cost.get(0));
            player.getInventory().setItem(10, cost.get(1));
            supplied = completed;
        } catch (Throwable error) { failure = error; }
    }

    private void client(TickEvent.ClientTickEvent tick) {
        if (tick.phase != TickEvent.Phase.END || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (root == null) {
                if (mc.getOverlay() != null) return;
                if (mc.screen instanceof ChangelogScreen) { mc.screen.onClose(); return; }
                if (!(mc.screen instanceof TitleScreen)) return;
                root = mc.gameDirectory.toPath();
                require(Files.isRegularFile(root.resolve("neutron-array.marker")), "Isolated test only");
                mc.createWorldOpenFlows().createFreshLevel("neutron-array", new LevelSettings("Neutron Array", GameType.CREATIVE,
                        false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(42, false, false), registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            if (failure != null) throw new AssertionError(failure);
            if (mc.level == null || completed == 0) return;
            if (stage == 0 && mc.screen == null && MetaMachine.getMachine(mc.level, hatch) instanceof NeutronArrayHatchMachine) {
                if (++delay < 15) return;
                require(mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(hatch), Direction.NORTH, hatch, false)).consumesAction(), "Right click not handled");
                stage = 1;
                delay = 0;
                return;
            }
            if (!(mc.screen instanceof ModularUIGuiContainer menu)) return;
            if (completed == 4 && stage == 7) {
                if (++delay < 12) return;
                done = true;
                Screenshot.grab(root.toFile(), "neutron-array-iv.png", mc.getMainRenderTarget(), message -> {
                    try { Files.writeString(root.resolve("passed.txt"), "Actual factory limits: 4096 -> 8192 -> 12288 -> 20480 -> 36864"); }
                    catch (Exception ex) { throw new IllegalStateException(ex); }
                    mc.execute(mc::stop);
                });
                return;
            }
            if (stage != completed * 2 - 1 && stage != completed * 2) return;
            if (++delay < 12) return;
            delay = 0;
            if (stage % 2 == 1) {
                for (int index = 0; index < menu.getMenu().slots.size(); index++) {
                    var slot = menu.getMenu().slots.get(index);
                    if (slot.container == mc.player.getInventory() && (slot.getContainerSlot() == 9 || slot.getContainerSlot() == 10)) {
                        mc.gameMode.handleInventoryMouseClick(menu.getMenu().containerId, index, 0, ClickType.QUICK_MOVE, mc.player);
                    }
                }
            } else {
                if (stage == 2) Screenshot.grab(root.toFile(), "neutron-array-i.png", mc.getMainRenderTarget(), message -> {});
                int x = menu.modularUI.getGuiLeft() + 168, y = menu.modularUI.getGuiTop() + 108;
                require(menu.mouseClicked(x, y, 0), "Upgrade button not handled");
                menu.mouseReleased(x, y, 0);
            }
            stage++;
        } catch (Throwable error) {
            done = true;
            error.printStackTrace();
            mc.stop();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
