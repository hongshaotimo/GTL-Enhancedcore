package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.machine.galaxy.StellarVortexSpaceStationMachine;
import com.gtl.enhancedcore.common.structure.CreateAggregation;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.StellarVortexStructure;
import com.gtl.enhancedcore.common.structure.StructureData;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.file.Files;
import java.nio.file.Path;
import java.math.BigInteger;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Preview uses real recipe ticks; only the separate ADD callback fixture drives progress and client status. */
@Mod("enhancedcore_audit")
public final class AggregationClientChecks {
    private static final boolean REFIT = Boolean.getBoolean("gtl.refit");
    private static final Path ROOT = Path.of("C:/IDEA/GTL-Enhancedcore/_work", REFIT ? "refit-20261213" : "aggregation-20261212");
    private RefitTour tour;
    private static final BlockPos CONTROLLER = new BlockPos(0, 182, -32);
    private static final BlockPos CENTER = new BlockPos(0, 128, 0);
    private static final String WORLD = "aggregation-fixture";
    private static final boolean PREVIEW = Boolean.getBoolean("gtl.aggregation.preview");
    private static final boolean RANGE = Boolean.getBoolean("gtl.aggregation.range");
    private static final BlockPos STATION = new BlockPos(384, 88, -42);
    private static final int[] OFFSETS = {-512, -256, 0};
    private record View(String name, int x, int z) {}
    private static final View[] VIEWS = {new View("near", -256, -320), new View("beyond", -256, -380),
            new View("far", -256, -435), new View("mixed", 250, -420), new View("return", -256, -320)};
    private int view, stable;
    private int state, ticks;
    private CompletableFuture<Void> ready;
    private WorkableMultiblockMachine machine;

    public AggregationClientChecks() { MinecraftForge.EVENT_BUS.addListener(this::tick); }

    private void tick(TickEvent.ClientTickEvent event) {
        if (state == 4 || event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.aggregation.audit")) return;
        var mc = Minecraft.getInstance();
        var dir = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        try {
            if (!dir.startsWith(ROOT) || !Files.isRegularFile(dir.resolve("aggregation.marker"))) {
                throw new AssertionError("Only the isolated aggregation visual fixture is allowed");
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
                    var world = server.getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation("kubejs:create")));
                    check(!CreateAggregation.canWork(server.overworld()) && CreateAggregation.canWork(world), "dimension");
                    check(world.getHeight() >= 256, "height=" + world.getHeight());
                    if (PREVIEW) world = server.overworld();
                    var player = server.getPlayerList().getPlayer(id);
                    if (!PREVIEW) for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                        var name = switch(slot) { case HEAD -> "helmet"; case CHEST -> "chestplate"; case LEGS -> "leggings"; default -> "boots"; };
                        player.setItemSlot(slot, item("magnetohydrodynamicallyconstrainedstarmatter_" + name));
                    }
                    player.teleportTo(world, 0.5, 181, -45, 0, 0);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    if (RANGE) {
                        for (int offset : OFFSETS) build(world, offset);
                        buildStation(player);
                        move(player, VIEWS[0]);
                    } else build(world, 0);
                }, server);
                mc.setScreen(null);
                mc.options.hideGui = true;
                state = 2;
                return;
            }
            if (!ready.isDone()) return;
            ready.join();
            if (tour != null) {
                if (tour.tick(mc, dir)) { state = 4; mc.stop(); }
                return;
            }
            if (++ticks > 600) throw new AssertionError("no synced controller: " + mc.level.dimension() + " " + mc.player.position());
            if (RANGE) {
                range(mc, dir);
                return;
            }
            if (!(mc.level.getBlockEntity(CONTROLLER) instanceof IMachineBlockEntity holder)) return;
            machine = (WorkableMultiblockMachine) holder.getMetaMachine();
            if (REFIT) {
                if (ticks >= 100 && machine.isFormed()) tour = new RefitTour(false, (world, at) -> {
                    if (at == -1) test(world);
                    else preview(world, at);
                });
                return;
            }
            if (state == 2) {
                if (PREVIEW && ticks == 25) {
                    var server = mc.getSingleplayerServer();
                    var id = mc.player.getUUID();
                    ready = CompletableFuture.runAsync(() -> server.getPlayerList().getPlayer(id).connection.teleport(.5,181,-41,0,0),server);
                }
                if (PREVIEW && ticks == 100) {
                    var server = mc.getSingleplayerServer();
                    ready = CompletableFuture.runAsync(() -> {
                        var m = (WorkableMultiblockMachine) MetaMachine.getMachine(server.overworld(), CONTROLLER);
                        System.out.println("LOOM auto formed="+m.isFormed()+" available="+m.isRecipeLogicAvailable()+" error=" +m.getMultiblockState().error);
                    }, server);
                }
                if (ticks < (PREVIEW ? 120 : 55) || !machine.isFormed()) return;
                System.out.println("LOOM camera=" + mc.player.position() + " view=" + mc.gameRenderer.getMainCamera().getPosition()+" screen="+mc.screen);
                shot(dir, "ports", mc);
                if (PREVIEW) mc.setScreen(new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.empty()) {
                    @Override public boolean isPauseScreen() { return false; }
                    @Override public void render(net.minecraft.client.gui.GuiGraphics graphics, int x, int y, float partial) {
                        graphics.renderTooltip(font, new ItemStack(block("gtceu:create_aggregation").getBlock()), 16, 60);
                    }
                });
                var server = mc.getSingleplayerServer();
                var id = mc.player.getUUID();
                ready = CompletableFuture.runAsync(() -> {
                    var player = server.getPlayerList().getPlayer(id);
                    if (PREVIEW) preview(player.serverLevel(), 0);
                    else test(player.serverLevel());
                    if (!PREVIEW) player.connection.teleport(106, 195, -158, 33.65F, 20F);
                }, server);
                state = 3;
                ticks = 0;
                return;
            }
            if (PREVIEW && state == 3) {
                if (ticks == 12) {
                    shot(dir, "tooltip", mc);
                    mc.setScreen(null);
                }
                if (ticks == 60) {
                    shot(dir, "front-running", mc);
                    var server = mc.getSingleplayerServer();
                    var id = mc.player.getUUID();
                    ready = CompletableFuture.runAsync(() -> server.getPlayerList().getPlayer(id).connection.teleport(106, 195, -158, 33.65F, 20F), server);
                }
                if (ticks == 205) shot(dir, "stopped", mc);
                if (ticks == 80 || ticks == 160 || ticks == 210) {
                    int at = ticks;
                    var server = mc.getSingleplayerServer();
                    ready = CompletableFuture.runAsync(() -> preview(server.overworld(), at), server);
                }
                if (ticks == 100 || ticks == 150) {
                    check(machine.getRecipeLogic().isWorking(), "client working");
                    shot(dir, "active-" + ticks, mc);
                }
                if (ticks == 220) {
                    check(!machine.getRecipeLogic().isWorking(), "client idle");
                    Files.writeString(dir.resolve("aggregation.json"), "{\"status\":\"PASS\",\"scope\":\"Overworld dirt preview, stop and collision\"}");
                    state = 4;
                    mc.stop();
                }
                return;
            }
            if (!machine.isFormed() || ticks < 100) return;
            if (ticks == 100) shot(dir, "formed", mc);
            if (ticks >= 100 && ticks < 245) machine.getRecipeLogic().setStatus(RecipeLogic.Status.WORKING);
            else machine.getRecipeLogic().setStatus(RecipeLogic.Status.IDLE);
            if (ticks == 165 || ticks == 230) {
                System.out.println("LOOM fps=" + mc.getFps());
                shot(dir, "active-" + ticks, mc);
            }
            if (ticks >= 270) {
                shot(dir, "stopped", mc);
                Files.writeString(dir.resolve("aggregation.json"), "{\"status\":\"PASS\",\"scope\":\"Formation, two ADD callbacks, wand bridge and client status simulation\"}");
                mc.stop();
                state = 4;
            }
        } catch (Throwable error) {
            error.printStackTrace();
            state = 4;
            mc.stop();
        }
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }

    private static ItemStack item(String id) {
        return new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("kubejs", id)));
    }

    private static BlockState block(String id) {
        return ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id)).defaultBlockState();
    }

    private static void build(ServerLevel world, int offset) {
        for (int x = -6; x <= 5; x++) for (int z = -6; z <= 5; z++) world.setChunkForced(x + (offset >> 4), z, true);
        var materials = new java.util.HashMap<Character, BlockState>();
        materials.put('O', block("gtlcore:enhance_hyper_mechanical_casing"));
        materials.put('V', block("gtlcore:lafium_mechanical_casing"));
        materials.put('A', block("gtlcore:degenerate_rhenium_constrained_casing"));
        materials.put('L', block("kubejs:glowing_iron_pillar"));
        materials.put('Q', block("gtlcore:iridium_casing"));
        materials.put('G', block("gtlcore:graviton_field_constraint_casing"));
        materials.put('P', block("gtlcore:dimension_injection_casing"));
        materials.put('B', block("gtlcore:hyper_mechanical_casing"));
        var samples = new java.util.HashMap<Character, BlockPos>();
        materials.put('F', block("kubejs:create_aggregatione_core"));
        materials.put('K', block("kubejs:spacetime_compression_field_generator"));
        materials.put('T', block("kubejs:dimensional_bridge_casing"));
        materials.put('C', block("gtlcore:create_casing"));
        materials.put('D', block("gtlcore:dimension_connection_casing"));
        materials.put('H', materials.get('D'));
        materials.put('E', block("gtceu:zpm_energy_input_hatch"));
        materials.put('I', block("gtceu:iv_input_bus"));
        materials.put('R', PartAbility.COMPUTATION_DATA_RECEPTION.getAllBlocks().iterator().next().defaultBlockState());
        try {
            int[] layer = {0};
            StructureData.read(StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/create_aggregation.pattern.gz")).forEachAisle(rows -> {
                int z = 94 - layer[0]++;
                for (int y = 0; y < rows.length; y++) for (int col = 0; col < 177; col++) {
                    char symbol = rows[y].charAt(col);
                    var state = materials.get(symbol);
                    if (state == null) continue;
                    var pos = CENTER.offset(offset+88-col, y-77, z);
                    samples.putIfAbsent(symbol, pos);
                    world.setBlock(pos, state, Block.UPDATE_CLIENTS);
                }
            });
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        world.setBlockAndUpdate(CONTROLLER.offset(offset,0,0), block("gtceu:create_aggregation"));
        if (RANGE) {
            var bus = (ItemBusPartMachine) MetaMachine.getMachine(world, CONTROLLER.offset(offset-4,1,0));
            check(bus.getInventory().insertItem(0, new ItemStack(Blocks.DIRT), false).isEmpty(), "range dirt");
            return;
        }
        var m = (WorkableMultiblockMachine) MetaMachine.getMachine(world, CONTROLLER);
        var lock = m.getPatternLock(); lock.lock();
        try {
            check(m.checkPattern(), "initial stable casings");
            if (REFIT) {
                var pos = CONTROLLER.offset(4,-1,0);
                var hatch = com.gtladd.gtladditions.api.machine.GTLAddPartAbility.INSTANCE.getTHREAD_MODIFIER();
                world.setBlockAndUpdate(pos, hatch.getAllBlocks().iterator().next().defaultBlockState());
                check(m.checkPattern(), "fourth hatch");
                world.setBlockAndUpdate(pos, materials.get('D'));
                check(m.checkPattern(), "three hatches and casing");
                System.out.println("REFIT optional hatch and casing accepted");
                return;
            }
            var legacy = Map.of('O', Blocks.OBSIDIAN, 'V', Blocks.CRYING_OBSIDIAN, 'A', Blocks.AMETHYST_BLOCK,
                    'L', Blocks.SEA_LANTERN, 'Q', Blocks.SMOOTH_QUARTZ, 'G', Blocks.GOLD_BLOCK,
                    'P', Blocks.PURPUR_BLOCK, 'B', Blocks.POLISHED_BLACKSTONE);
            for (var entry : legacy.entrySet()) {
                var pos = samples.get(entry.getKey());
                world.setBlock(pos, entry.getValue().defaultBlockState(), Block.UPDATE_CLIENTS);
                check(!m.checkPattern(), "accepted legacy " + entry.getKey());
                world.setBlock(pos, materials.get(entry.getKey()), Block.UPDATE_CLIENTS);
            }
            check(m.checkPattern(), "repair stable casings");
            System.out.println("LOOM rejected eight legacy blocks; repaired");
            if (PREVIEW) return; // Normal block entity loading installs the GT tick subscriptions.
            System.out.println("LOOM controller=" + m + " front=" + m.getFrontFacing() + " up=" + m.getUpwardsFacing());
            long start = System.nanoTime();
            boolean result = m.checkPattern();
            System.out.println("LOOM match=" + result + " ms=" + (System.nanoTime()-start)/1e6 + " pos=" + m.getMultiblockState().getPos());
            check(result, "pattern: " + m.getMultiblockState().error);
            if (!m.isFormed()) m.onStructureFormed();
        } finally { lock.unlock(); }
    }

    private static void buildStation(ServerPlayer player) {
        var world = player.serverLevel();
        var definition = GTLEnhancedcoreMachines.getStellarVortexStation();
        var blueprint = StellarVortexStructure.preview(definition);
        var input = STATION.offset(-4,-1,0);
        var chunks = new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        for (int x=0; x<451; x++) for (int y=0; y<219; y++) for (int z=0; z<219; z++) {
            var cell = blueprint[x][y][z];
            if (cell == null) continue;
            var pos = STATION.offset(x-225,y-69,z-67);
            var chunk = new net.minecraft.world.level.ChunkPos(pos);
            if (chunks.add(chunk)) world.setChunkForced(chunk.x,chunk.z,true);
            if (!pos.equals(STATION)) world.setBlock(pos, pos.equals(input) ? block("gtceu:iv_input_bus") : cell.getBlockState(), Block.UPDATE_CLIENTS);
        }
        world.setBlockAndUpdate(STATION, definition.defaultBlockState());
        var station = (StellarVortexSpaceStationMachine) MetaMachine.getMachine(world, STATION);
        station.onMachinePlaced(player, ItemStack.EMPTY);
        if (REFIT) station.increaseAstralArrayCount(64);
        var bus = (ItemBusPartMachine) MetaMachine.getMachine(world, input);
        bus.getCircuitInventory().setStackInSlot(0, IntCircuitBehaviour.stack(1));
        WirelessEnergyManager.addEUToGlobalEnergyMap(station.getUserId(),
                BigInteger.valueOf(StellarVortexSpaceStationMachine.EU_PER_TICK).multiply(BigInteger.valueOf(5000)), station);
    }

    private static void move(ServerPlayer player, View view) {
        player.connection.teleport(view.x + .5, 135, view.z + .5, 0, 1);
    }

    private void range(Minecraft mc, Path dir) throws Exception {
        var target = VIEWS[view];
        var camera = mc.gameRenderer.getMainCamera().getPosition();
        var volumes = DraconicVolumes.of(mc.level);
        boolean mixed = target.name.equals("mixed");
        int running = 0;
        for (var shell : volumes.looms()) {
            if (mixed && shell.origin.x < 0) continue;
            if (shell.machine.isFormed() && shell.machine.getRecipeLogic().isWorking()) running++;
        }
        boolean station = volumes.stations().length == 1 && volumes.stations()[0].bounds != null
                && volumes.stations()[0].machine.isFieldActive();
        if (ticks % 60 == 0) System.out.println("RANGE waiting=" + target.name + " running=" + running + " station=" + station + " camera=" + camera);
        if (Math.abs(camera.x-target.x-.5) > 1 || Math.abs(camera.z-target.z-.5) > 1
                || running != (mixed ? 1 : OFFSETS.length) || mixed && !station) {
            stable = 0;
            return;
        }
        if (REFIT && mixed && volumes.stations()[0].machine.getAstralArrayCount() != 64) return;
        if (++stable < 45) return;
        System.out.println("RANGE shot=" + target.name + " running=" + running + " station=" + station + " camera=" + camera);
        shot(dir, target.name, mc);
        stable = ticks = 0;
        if (++view == VIEWS.length) {
            if (REFIT) {
                tour = new RefitTour(STATION.getX());
                return;
            }
            Files.writeString(dir.resolve("aggregation.json"), "{\"status\":\"PASS\",\"scope\":\"32 chunks, 3 dirt looms at 320/380/435, powered station with loom at 420, return to 320\"}");
            state = 4;
            mc.stop();
            return;
        }
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        var next = VIEWS[view];
        ready = CompletableFuture.runAsync(() -> move(server.getPlayerList().getPlayer(id), next), server);
    }

    private static void preview(ServerLevel world, int tick) {
        var m = (WorkableMultiblockMachine) MetaMachine.getMachine(world, CONTROLLER);
        var logic = m.getRecipeLogic();
        var bus = ((ItemBusPartMachine) MetaMachine.getMachine(world, CONTROLLER.offset(-4, 1, 0))).getInventory();
        var arm = CENTER.offset(91, 20, -38);
        var hit = new net.minecraft.world.phys.AABB(arm).deflate(.05);
        System.out.println("LOOM available=" + m.isRecipeLogicAvailable()+" err="+m.getMultiblockState().error+" enabled="+logic.isWorkingEnabled());
        System.out.println("LOOM preview tick=" + tick + " status=" + logic.getStatus() + " elapsed=" + logic.getTotalContinuousRunningTime() + " progress=" + logic.getProgress()
                + " recipe=" + (logic.getLastRecipe() == null ? "none" : logic.getLastRecipe().id) + " dirt=" + bus.getStackInSlot(0));
        check(world.isEmptyBlock(arm) && !world.noCollision(hit), "missing arm collision");
        check(world.noCollision(hit.move(0,0,1)), "old arm collision retained");
        for (int dx : new int[]{-4,0,4}) for (int dy : dx == 0 ? new int[]{0} : new int[]{-1,1})
            check(world.noCollision(new net.minecraft.world.phys.AABB(CONTROLLER.offset(dx,dy,-1)).expandTowards(0,0,-11).deflate(.04)), "blocked port");
        check(world.noCollision(new net.minecraft.world.phys.AABB(CENTER).inflate(1)), "work area blocked");
        check(world.noCollision(new net.minecraft.world.phys.AABB(CONTROLLER.north()).deflate(.05)), "controller blocked");
        if (tick == 0) {
            check(CreateAggregation.canWork(world) == REFIT, "normal dimension lock");
            check(bus.insertItem(0, new ItemStack(Blocks.DIRT), false).isEmpty(), "dirt refused");
        } else if (tick == 210) {
            check(!logic.isWorking(), "still running");
            m.onStructureInvalid();
            com.gtl.enhancedcore.common.structure.DraconicVolumes.of(world).update();
            check(world.noCollision(hit), "phantom shell");
        } else {
            check(logic.isWorking() && logic.getLastRecipe().data.getBoolean(CreateAggregation.PREVIEW), "preview not running");
            check(logic.getTotalContinuousRunningTime() > 20, "no completed preview cycle");
            check(bus.getStackInSlot(0).getCount() == 1 && world.isEmptyBlock(CENTER), "preview changed input/output");
            if (tick == 160) bus.setStackInSlot(0, ItemStack.EMPTY);
        }
    }

    private static void test(ServerLevel world) {
        var m = (WorkableMultiblockMachine) MetaMachine.getMachine(world, CONTROLLER);
        var old = CONTROLLER.below(16);
        var upper = CENTER.above(29);
        var lower = CENTER.below(26);
        check(m.isFormed() && m.getParts().size() == 3, "parts=" + m.getParts());
        check(CENTER.equals(CreateAggregation.fromCore(world, upper)) && CENTER.equals(CreateAggregation.fromCore(world, lower)), "stabilizers");
        var bus = ((ItemBusPartMachine) MetaMachine.getMachine(world, CONTROLLER.offset(-4, 1, 0))).getInventory();
        var work = m.getDefinition().getOnWorking();
        world.setBlockAndUpdate(old, block("kubejs:command_block_broken"));
        for (String prefix : new String[]{"chain", "repeating"}) {
            var input = block("kubejs:" + (prefix.equals("chain") ? "" : "chain_") + "command_block_broken");
            world.setBlockAndUpdate(CENTER, input);
            m.getRecipeLogic().setProgress(19);
            check(work.test(m) && world.getBlockState(CENTER) == input, "missing core");
            var stack = item(prefix + "_command_block_core"); stack.setCount(2);
            bus.setStackInSlot(0, stack);
            m.getRecipeLogic().setProgress(18);
            check(work.test(m) && world.getBlockState(CENTER) == input, "early consumption");
            m.getRecipeLogic().setProgress(19);
            check(work.test(m) && work.test(m) && world.getBlockState(CENTER) == block("minecraft:" + prefix + "_command_block")
                    && bus.getStackInSlot(0).getCount() == 1, "payment " + prefix + " " + world.getBlockState(CENTER));
            check(world.getBlockState(old) == block("kubejs:command_block_broken"), "legacy cell");
            CreateAggregation.useWand(world, lower, ItemStack.EMPTY, true);
            check(world.isEmptyBlock(CENTER), "recover");
            bus.setStackInSlot(0, ItemStack.EMPTY);
        }
        m.getRecipeLogic().setProgress(0);
        var stack = new ItemStack(Blocks.COMMAND_BLOCK, 2);
        CreateAggregation.useWand(world, upper, stack, false);
        CreateAggregation.useWand(world, lower, stack, false);
        check(stack.getCount() == 1 && world.getBlockState(CENTER).is(Blocks.COMMAND_BLOCK), "wand");
        var lock = m.getPatternLock(); lock.lock();
        try {
            for (var core : new BlockPos[]{upper, lower}) {
                var original = world.getBlockState(core);
                world.removeBlock(core, false);
                CreateAggregation.afterBreak(world, core, CENTER);
                check(!m.checkPattern() && world.isEmptyBlock(CENTER), "broken " + core);
                world.setBlockAndUpdate(core, original);
                check(m.checkPattern(), "repair " + core);
            }
            if (!m.isFormed()) m.onStructureFormed();
        } finally { lock.unlock(); }
        System.out.println("LOOM callbacks and two repairs passed");
    }

    private static void shot(Path dir, String name, Minecraft mc) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(dir.resolve(name + ".png"));
        }
    }
}
