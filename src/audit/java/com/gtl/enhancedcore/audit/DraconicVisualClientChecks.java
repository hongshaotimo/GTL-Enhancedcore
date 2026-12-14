package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.client.renderer.DraconicCollapseEffects;
import com.gtl.enhancedcore.common.structure.StructureData;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.client.renderer.MachineShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Fresh isolated world with real blueprint blocks and simulated formation; recipe logic stays idle. */
@Mod("enhancedcore_audit")
public final class DraconicVisualClientChecks {
    private static final Path ROOT = Path.of("C:/IDEA/GTL-Enhancedcore/_work/draconic-visual-20261211");
    private static final BlockPos CONTROLLER = new BlockPos(0, 132, -33);
    private static final BlockPos HATCH = CONTROLLER.offset(33, -1, 32);
    private static final String WORLD = "draconic-visual-fixture";
    private int state, ticks;
    private CompletableFuture<Void> ready;
    private WorkableMultiblockMachine machine;

    public DraconicVisualClientChecks() { MinecraftForge.EVENT_BUS.addListener(this::tick); }

    private void tick(TickEvent.ClientTickEvent event) {
        if (state == 4 || event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.draconicVisual.audit")) return;
        var mc = Minecraft.getInstance();
        var dir = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        try {
            if (!dir.startsWith(ROOT) || !Files.isRegularFile(dir.resolve("draconic-visual.marker"))) {
                throw new AssertionError("Only the isolated draconic visual fixture is allowed");
            }
            if (state == 0) {
                if (mc.getOverlay() != null || mc.screen == null) return;
                if (mc.level != null || Files.exists(dir.resolve("saves").resolve(WORLD))) {
                    throw new AssertionError("A new fixture world is required");
                }
                mc.createWorldOpenFlows().createFreshLevel(WORLD, new LevelSettings(WORLD, GameType.CREATIVE,
                        false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1211L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                state = 1;
                return;
            }
            if (mc.player == null || mc.getOverlay() != null) return;
            if (state == 1) {
                var server = mc.getSingleplayerServer();
                var id = mc.player.getUUID();
                ready = CompletableFuture.runAsync(() -> {
                    var world = server.overworld();
                    buildFixture(world);
                    world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                    world.setDayTime(3200);
                    var player = server.getPlayerList().getPlayer(id);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    player.connection.teleport(83.5, 159.5, 44.5, 118.0F, 16.01F);
                }, server);
                mc.setScreen(null);
                mc.options.hideGui = true;
                state = 2;
            } else if (state == 2) {
                if (!ready.isDone()) return;
                ready.join();
                if (!(mc.level.getBlockEntity(CONTROLLER) instanceof IMachineBlockEntity holder) || ++ticks < 50) return;
                machine = (WorkableMultiblockMachine) holder.getMetaMachine();
                shot(dir, "unformed", mc);
                setFormed(machine, true);
                var server = mc.getSingleplayerServer();
                ready = CompletableFuture.runAsync(() -> collisionFixture(server.overworld()), server);
                state = 3;
                ticks = 0;
            } else {
                if (!ready.isDone()) return;
                ready.join();
                ++ticks;
                setFormed(machine, ticks < 205);
                if (machine.getRecipeLogic().isWorking()) throw new AssertionError("Fixture must stay idle");
                if (ticks == 45 || ticks == 125) {
                    if (Boolean.getBoolean("gtl.draconicVisual.requireShaderPack") && !MachineShaders.shaderPack())
                        throw new AssertionError("The requested shader pack must be active");
                    shot(dir, "idle-" + ticks, mc);
                }
                if (ticks == 132) {
                    var server = mc.getSingleplayerServer();
                    var player = mc.player.getUUID();
                    server.execute(() -> server.getPlayerList().getPlayer(player).connection.teleport(.5, 130.88, -39.5, 0.0F, 0.0F));
                }
                if (ticks == 156) {
                    shot(dir, "native-controller", mc);
                    var server = mc.getSingleplayerServer();
                    var player = mc.player.getUUID();
                    server.execute(() -> server.getPlayerList().getPlayer(player).connection.teleport(48.5, 136, 6.5, 117.3F, 16.3F));
                }
                if (ticks == 190) shot(dir, "native-port", mc);
                if (ticks == 240) {
                    shot(dir, "disassembled", mc);
                    Files.writeString(dir.resolve("draconic-visual.json"), "{\"status\":\"PASS\",\"scope\":\"Formed frame, native ports, masked lamps and entity movement; formed state injected, recipe idle.\"}");
                    state = 4;
                    mc.stop();
                }
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            try { Files.writeString(dir.resolve("draconic-visual.json"), "{\"status\":\"FAIL\"}"); }
            catch (Exception ignored) { }
            state = 4;
            mc.stop();
        }
    }

    private static void collisionFixture(ServerLevel level) {
        try {
            var controller = (IMachineBlockEntity) level.getBlockEntity(CONTROLLER);
            var machine = (MultiblockControllerMachine) controller.getMetaMachine();
            var volumes = DraconicVolumes.of(level);
            var placement = DraconicModel.Placement.of(machine, machine.getFrontFacing(), machine.getUpwardsFacing(), machine.isFlipped());
            var ring = BlockPos.of(placement.pos(43, 0, 0));
            var center = Vec3.atCenterOf(ring);
            var outward = Vec3.atLowerCornerOf(placement.x());
            var point = AABB.ofSize(center, .4, .4, .4);
            if (!level.noCollision(point)) throw new AssertionError("Unformed ring must be empty");
            setFormed(machine, true);
            volumes.update();
            if (!level.getBlockState(HATCH).is(block("gtceu:iv_input_bus").getBlock()))
                throw new AssertionError("Missing item bus in original east port at " + HATCH);
            var cap = BlockPos.of(placement.pos(0, 39, 0));
            var mk5 = BlockPos.of(placement.pos(0, 0, -32));
            var rearPad = BlockPos.of(placement.pos(0, 1, 33));
            var lamp = BlockPos.of(placement.pos(2, 2, -33));
            var innerLamp = BlockPos.of(placement.pos(6, 1, 15));
            for (var nativePos : new BlockPos[]{CONTROLLER, HATCH, cap, mk5, rearPad}) {
                var nativeState = level.getBlockState(nativePos);
                if (nativeState.isAir() || volumes.hidden(nativePos.asLong(), nativeState)
                        || volumes.collision(nativePos, nativeState) != null)
                    throw new AssertionError("Native port or joint was replaced at " + nativePos);
            }
            var lampState = level.getBlockState(lamp);
            if (!volumes.hidden(lamp.asLong(), lampState) || !volumes.outline(lamp, lampState).isEmpty()
                    || !volumes.hidden(innerLamp.asLong(), level.getBlockState(innerLamp)))
                throw new AssertionError("Formed frame still has protruding lamp blocks");
            var span = BlockPos.of(placement.pos(15, 19, 0));
            if (!volumes.hidden(span.asLong(), level.getBlockState(span)))
                throw new AssertionError("Angled beam span still has visible staircase blocks");
            if (volumes.collision(ring, level.getBlockState(ring)) == null)
                throw new AssertionError("Ring missing from fitted volume at " + ring);
            if (level.getChunkForCollisions(ring.getX() >> 4, ring.getZ() >> 4) == null)
                throw new AssertionError("Ring cell is in an unloaded chunk at " + ring);
            if (!level.getBlockCollisions(null, point).iterator().hasNext())
                throw new AssertionError("Vanilla swept iterator missed ring at " + ring);
            if (level.noCollision(point)) throw new AssertionError("Radium intersection missed ring at " + ring);
            var stand = EntityType.ARMOR_STAND.create(level);
            stand.setPos(center.add(outward.scale(3)).add(0, -.5, 0));
            stand.move(MoverType.SELF, outward.scale(-6));
            if (stand.position().subtract(center).dot(outward) < .5)
                throw new AssertionError("Entity passed through the formed ring: " + stand.position());
            setFormed(machine, false);
            volumes.update();
            if (!level.noCollision(point) || volumes.hidden(lamp.asLong(), lampState))
                throw new AssertionError("Formed geometry remained after disassembly");
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    private static void buildFixture(ServerLevel world) {
        var definition = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(DraconicCollapseEffects.ID);
        var controller = definition.defaultBlockState().setValue(
                ((MetaMachineBlock) definition.getBlock()).rotationState.property, Direction.NORTH);
        var mk5 = block("gtlcore:fusion_casing_mk5");
        var materials = Map.of('A', block("gtlcore:dragon_strength_tritanium_casing"),
                'B', block("gtlcore:hyper_mechanical_casing"), 'D', mk5, 'X', mk5,
                'E', block("gtceu:red_lamp"), 'C', controller);
        try {
            var resource = "/data/gtl_enhancedcore/structures/gtl/draconic_collapse_core.pattern.gz";
            int[] aisle = {0};
            StructureData.read(StructureData.class.getResourceAsStream(resource)).forEachAisle(rows -> {
                int z = 66 - aisle[0]++;
                for (int y = 0; y < rows.length; y++) {
                    for (int column = 0; column < rows[y].length(); column++) {
                        BlockState material = materials.get(rows[y].charAt(column));
                        if (material != null) {
                            world.setBlock(CONTROLLER.offset(33 - column, y - 40, z), material, Block.UPDATE_CLIENTS);
                        }
                    }
                }
            });
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        var hatch = block("gtceu:iv_input_bus");
        world.setBlock(HATCH, hatch.setValue(((MetaMachineBlock) hatch.getBlock()).rotationState.property,
                Direction.EAST), Block.UPDATE_CLIENTS);
    }

    private static BlockState block(String id) {
        return ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id)).defaultBlockState();
    }

    private static void shot(Path dir, String name, Minecraft mc) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(dir.resolve(name + ".png"));
        }
    }

    private static void setFormed(MultiblockControllerMachine machine, boolean value) throws ReflectiveOperationException {
        var field = MultiblockControllerMachine.class.getDeclaredField("isFormed");
        field.setAccessible(true);
        field.setBoolean(machine, value);
    }
}
