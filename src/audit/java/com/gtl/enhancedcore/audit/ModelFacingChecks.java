package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gtl.enhancedcore.common.lgc.Lgc1Clock;
import com.gtl.enhancedcore.common.lgc.Lgc1Site;
import com.gtl.enhancedcore.common.structure.*;
import com.gtl.enhancedcore.client.renderer.ShellClient;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/** One fresh flat world. Let GT choose the direction from the blocks, never set a controller facing. */
@Mod("enhancedcore_audit")
public final class ModelFacingChecks {
    private static final Direction[] FRONTS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final BlockPos[] CENTERS = {new BlockPos(-23, 80, -23), new BlockPos(23, 80, -23),
            new BlockPos(23, 80, 23), new BlockPos(-23, 80, 23)};
    private static final BlockPos LOOM = new BlockPos(480, 175, 0), GATE = new BlockPos(960, 48, 0);
    private final Map<String, Object> results = Collections.synchronizedMap(new LinkedHashMap<>());
    private final List<String> errors = Collections.synchronizedList(new ArrayList<>());
    private final List<EnergyHatchPartMachine> energy = new ArrayList<>();
    private final List<ItemBusPartMachine> inputs = new ArrayList<>();
    private final List<FluidHatchPartMachine> tanks = new ArrayList<>();
    private final long[] collected = new long[4];
    private final Matrix4f[] closeView = new Matrix4f[2];
    private final List<WorkableMultiblockMachine> gas = new ArrayList<>();
    private Path dir;
    private String run;
    private volatile boolean start, stopped, done;
    private volatile int shot = -1;
    private int client, ticks, age, phase, frames, wait;
    private WorkableMultiblockMachine giant;

    public ModelFacingChecks() {
        if (!Boolean.getBoolean("gtl.modelFacingChecks")) return;
        MinecraftForge.EVENT_BUS.addListener(this::client);
        MinecraftForge.EVENT_BUS.addListener(this::server);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
    }

    private void stopped(ServerStoppedEvent e) { stopped = true; }

    private void note(String key, Object value) {
        results.put(key, value);
        System.out.println("[model-facing] " + key + " " + value);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    private void fail(Throwable ex) {
        var trace = new StringWriter();
        ex.printStackTrace(new PrintWriter(trace));
        errors.add(trace.toString());
        ex.printStackTrace();
        done = true;
    }

    private void client(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.getOverlay() != null) return;
            if (client == 0) {
                dir = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                require(dir.getParent().getParent().endsWith("_work") && Files.isRegularFile(dir.resolve("facing.marker")), "Isolation");
                run = Files.readString(dir.resolve("facing.mode")).trim();
                require(run.matches("v[0-9]+"), "Run name");
                if (mc.screen instanceof com.gtl.enhancedcore.client.gui.ChangelogScreen) { mc.screen.onClose(); return; }
                if (!(mc.screen instanceof TitleScreen)) return;
                var save = "facing-" + run;
                require(!Files.exists(dir.resolve("saves/" + save)) && mc.getConnection() == null, "New world only");
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                client++;
                mc.createWorldOpenFlows().createFreshLevel(save,
                        new LevelSettings("Model facing", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261229L, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            } else if (client == 1 && mc.level != null && mc.player != null && mc.getSingleplayerServer() != null) {
                mc.setScreen(null);
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                client++;
                start = true;
            } else if (client == 2 && done) {
                client++;
                mc.level.disconnect();
                mc.clearLevel();
                mc.setScreen(new TitleScreen());
            } else if (client == 2 && shot >= 0) {
                if (++frames < (shot == 0 || shot >= 4 ? 110 : 42)) return;
                int i = shot;
                if (i >= 6) {
                    if (i == 8) {
                        if (!checkReturn(mc)) {
                            require(frames < 450, "Missing collectors after return");
                            return;
                        }
                    } else if (!checkDistant(mc, i == 6)) {
                        require(frames < 320, "No distant shell " + i);
                        return;
                    }
                    capture(mc, i == 8 ? "four" : i == 6 ? "loom-far" : "gate-far");
                    return;
                }
                BlockPos pos = i < 4 ? controller(i) : i == 4 ? LOOM : GATE;
                var owner = MetaMachine.getMachine(mc.level, pos);
                if (!(owner instanceof WorkableMultiblockMachine machine) || !machine.isFormed()) {
                    require(frames < 700, "Client not formed at " + pos);
                    return;
                }
                String label = i < 4 ? FRONTS[i].getName() : i == 4 ? "loom" : "gate";
                var front = i < 4 ? FRONTS[i] : i == 4 ? Direction.WEST : Direction.EAST;
                if (i < 4) {
                    var image = Lgc1Site.images(mc.level).stream().filter(e -> e.controller().equals(pos)).findFirst();
                    if (image.isEmpty()) { require(frames < 700, "Missing image " + pos); return; }
                    var clock = image.get().clock();
                    if (clock.state() != Lgc1Clock.RUN) {
                        require(frames < 300, "Missing rotation " + label + " " + clock);
                        return;
                    }
                    note(label + "Clock", clock.toString());
                    note(label + "Image", image.get().placement().toString());
                    require(image.get().placement().equals(checkGas(mc.level, i)), "Image mismatch " + label);
                } else checkGiant(machine, i == 4);
                require(FormedFacing.of(machine) == front, "Client " + label + " got " + FormedFacing.of(machine));
                note(label + "Client", FormedFacing.of(machine).getName());
                capture(mc, label);
            } else if (client == 3 && stopped) {
                Files.writeString(dir.resolve("facing-" + run + ".json"), new GsonBuilder().setPrettyPrinting().create().toJson(
                        Map.of("status", errors.isEmpty() ? "PASS" : "FAIL", "events", results, "errors", errors)));
                client++;
                mc.stop();
            }
        } catch (Throwable ex) {
            fail(ex);
            if (client != 2) mc.stop();
        }
    }

    private void capture(Minecraft mc, String label) throws Exception {
        try (var img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            img.writeToFile(dir.resolve(label + "-" + run + ".png"));
        }
        frames = 0;
        shot = -1;
    }

    // Observe the existing client lease only. Do not inject packets or load missing controller chunks.
    private boolean checkDistant(Minecraft mc, boolean loom) throws ReflectiveOperationException {
        var p = loom ? LOOM : GATE;
        if (mc.level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null) return false;
        var get = ShellClient.class.getDeclaredMethod("images", ShellImage.Kind.class);
        get.setAccessible(true);
        var images = (Object[]) get.invoke(null, loom ? ShellImage.Kind.LOOM : ShellImage.Kind.GATE);
        for (var image : images) {
            var field = image.getClass().getDeclaredField("shape");
            field.setAccessible(true);
            var shape = (ShellImage.Shape) field.get(image);
            if (!shape.controller().equals(p)) continue;
            var center = loom ? LOOM.below(54).east(32) : GATE.above(87);
            require(shape.origin().equals(center) && shape.basis().equals(closeView[loom ? 0 : 1], 0.00001f),
                    "Distant pose " + shape);
            note("distant-" + shape.kind(), List.of(shape.origin().toShortString(), shape.axes()));
            return true;
        }
        return false;
    }

    private boolean checkReturn(Minecraft mc) {
        for (int i = 0; i < 4; i++) {
            var p = controller(i);
            var image = Lgc1Site.images(mc.level).stream().filter(e -> e.controller().equals(p)).findFirst();
            if (!(MetaMachine.getMachine(mc.level, p) instanceof WorkableMultiblockMachine m)
                    || !m.isFormed() || image.isEmpty()) return false;
            require(image.get().placement().equals(checkGas(mc.level, i)), "Reload " + FRONTS[i]);
        }
        note("return", "all four client poses and contacts");
        return true;
    }

    private static BlockPos controller(int i) { return CENTERS[i].above(2).relative(FRONTS[i], 6); }

    private DraconicModel.Placement checkGas(Level level, int i) {
        var m = (WorkableMultiblockMachine) MetaMachine.getMachine(level, controller(i));
        var p = Lgc1Site.placement(m);
        Direction front = FRONTS[i], left = front.getCounterClockWise();
        var label = (level.isClientSide ? "client-" : "server-") + front;
        var pos = CENTERS[i].relative(left, 7).above(10).relative(front, 5);
        require(!m.hasFrontFacing() && FormedFacing.of(m) == front, label + " matched " + FormedFacing.of(m) + " " + p);
        require(p.origin().equals(CENTERS[i]) && p.pos(0, 2, 6) == controller(i).asLong()
                && p.pos(7, 10, 5) == pos.asLong(), "Misplaced " + label + " " + p);
        var v = DraconicVolumes.of(level);
        var shape = v.collision(pos, level.getBlockState(pos));
        require(level.isEmptyBlock(pos) && shape != null && !shape.isEmpty(), "No contact " + label + " " + pos);
        long voxels = Math.round(4096 * shape.toAabbs().stream().mapToDouble(b -> b.getXsize()*b.getYsize()*b.getZsize()).sum());
        require(voxels == 1910, "Wrong contact " + label + " " + voxels);
        if (i > 0) {
            // The exact same north-only pillar used to land here, one block south of the controller.
            var old = controller(i).offset(-7, 8, 1);
            var stale = v.collision(old, level.getBlockState(old));
            require(stale == null || stale.isEmpty(), "Ghost contact " + label + " " + old);
        }
        note(label, List.of(controller(i).toShortString(), p.origin().toShortString(), pos.toShortString(), voxels));
        return p;
    }

    private void checkGiant(WorkableMultiblockMachine m, boolean loom) {
        var v = DraconicVolumes.of(m.getLevel());
        if (m.isRemote()) {
            for (int i = 0; i < 4; i++) {
                var p = controller(i);
                require(m.getLevel().getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "Gas chunk retained");
            }
        }
        if (loom) {
            var center = LOOM.below(54).east(32);
            var shell = Arrays.stream(v.looms()).filter(s -> s.machine == m).findFirst().orElseThrow();
            require(CreateAggregation.workCell(m).equals(center) && shell.origin.equals(Vec3.atCenterOf(center))
                    && shell.basis.m20() == 1 && shell.basis.m02() == -1, "Loom transform " + shell.origin + " " + shell.basis);
            if (m.isRemote()) closeView[0] = new Matrix4f(shell.basis);
        } else {
            var layout = Arrays.stream(v.gates()).filter(s -> s.machine == m).findFirst().orElseThrow().layout();
            require(layout != null && layout.placement().origin().equals(GATE.above(87))
                    && layout.placement().z().equals(new BlockPos(-1,0,0))
                    && layout.bounds().getZsize() == 285 && layout.bounds().getXsize() == 145, "Gate transform " + layout);
            if (m.isRemote()) closeView[1] = new Matrix4f(layout.basis());
        }
    }

    private static BlockState state(String key) {
        return Objects.requireNonNull(ForgeRegistries.BLOCKS.getValue(new ResourceLocation(key))).defaultBlockState();
    }

    private static MetaMachine place(ServerPlayer player, BlockPos pos, BlockState state, Direction side) {
        player.serverLevel().setBlockAndUpdate(pos, state);
        var part = MetaMachine.getMachine(player.serverLevel(), pos);
        if (part instanceof IMachineLife life) life.onMachinePlaced(player, ItemStack.EMPTY);
        if (part.hasFrontFacing()) part.setFrontFacing(side);
        return part;
    }

    private static MachineDefinition highest(MachineDefinition[] defs) {
        for (int i = defs.length-1; i >= 0; i--) if (defs[i] != null) return defs[i];
        throw new AssertionError("Missing part");
    }

    private WorkableMultiblockMachine build(ServerPlayer player, ResourceLocation id, BlockPos ctrl, Direction front) {
        var level = player.serverLevel();
        boolean collector = id.equals(Lgc1Site.ID), loom = id.equals(CreateAggregation.ID);
        var def = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(id);
        var pattern = (BlockPatternAccessor) def.getPatternFactory().get();
        var cells = pattern.gtlEnhancedcore$getBlockMatches();
        var center = pattern.enhanced$getCenterOffset();
        var cache = new IdentityHashMap<TraceabilityPredicate, BlockState>();
        var ports = new ArrayList<BlockPos>();
        var casing = state(collector ? "gtceu:solid_machine_casing" : "gtceu:opv_machine_casing");
        int placed = 0;
        var chunks = new HashSet<ChunkPos>();
        for (int z = 0; z < cells.length; z++) for (int y = 0; y < cells[z].length; y++) {
            for (int x = 0; x < cells[z][y].length; x++) {
                var rule = cells[z][y][x];
                if (rule.isAny() || rule.isController) continue;
                var pos = ctrl.relative(front.getCounterClockWise(), x-center[0]).above(y-center[1]).relative(front, z-center[4]);
                BlockState block = cache.get(rule);
                if (block == null) {
                    var states = Stream.concat(rule.common.stream(), rule.limited.stream())
                            .filter(s -> s.candidates != null).flatMap(s -> Arrays.stream(s.candidates.get()))
                            .map(s -> s.getBlockState()).toList();
                    if (!loom && states.size() > 1 && states.stream().anyMatch(s -> s.is(casing.getBlock()))) {
                        ports.add(pos);
                        block = casing;
                    } else {
                        block = states.getFirst();
                        cache.put(rule, block);
                    }
                }
                if (loom && z == 126 && y == 130 && x == 84) block = state("gtlcore:dimension_connection_casing");
                if (loom && z == 126 && y == 130 && x == 92) block = state("gtceu:zpm_energy_input_hatch");
                if (loom && z == 126 && y == 132 && x == 92) block = state("gtceu:iv_input_bus");
                if (loom && z == 126 && y == 132 && x == 84)
                    block = PartAbility.COMPUTATION_DATA_RECEPTION.getAllBlocks().iterator().next().defaultBlockState();
                if (!collector) {
                    var chunk = new ChunkPos(pos);
                    if (chunks.add(chunk)) level.setChunkForced(chunk.x, chunk.z, true);
                }
                level.setBlock(pos, block, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                placed++;
            }
        }
        note(id.getPath() + "-" + front, List.of(placed, ports.size(), chunks.size()));
        if (collector) {
            place(player, ports.get(0), GTMachines.AUTO_MAINTENANCE_HATCH.defaultBlockState(), front);
            energy.add((EnergyHatchPartMachine) place(player, ports.get(1), GTMachines.ENERGY_INPUT_HATCH[7].defaultBlockState(), front));
            inputs.add((ItemBusPartMachine) place(player, ports.get(2), GTMachines.ITEM_IMPORT_BUS[7].defaultBlockState(), front));
            tanks.add((FluidHatchPartMachine) place(player, ports.get(3), GTMachines.FLUID_EXPORT_HATCH[7].defaultBlockState(), front));
        } else if (!loom) {
            require(ports.size() == 8, "Gate hatches " + ports);
            place(player, ports.get(0), highest(GTMachines.ENERGY_INPUT_HATCH_16A).defaultBlockState(), Direction.UP);
            place(player, ports.get(1), highest(GTMachines.ITEM_IMPORT_BUS).defaultBlockState(), Direction.UP);
        }
        level.setBlockAndUpdate(ctrl, def.defaultBlockState());
        var m = (WorkableMultiblockMachine) MetaMachine.getMachine(level, ctrl);
        if (collector && m instanceof IMachineLife life) life.onMachinePlaced(player, ItemStack.EMPTY);
        return m;
    }

    private static void look(ServerPlayer user, BlockPos center, Direction front, int distance, int side, int height) {
        var target = Vec3.atCenterOf(center);
        var eye = Vec3.atCenterOf(center.relative(front, distance).relative(front.getClockWise(), side).above(height));
        var v = target.subtract(eye);
        user.connection.teleport(eye.x, eye.y-user.getEyeHeight(), eye.z,
                (float)Math.toDegrees(Math.atan2(-v.x, v.z)), (float)Math.toDegrees(Math.atan2(-v.y, v.horizontalDistance())));
    }

    private void advance() { age = 0; phase++; }

    private void server(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !start || done || e.getServer().getPlayerList().getPlayers().isEmpty()) return;
        try {
            var player = e.getServer().getPlayerList().getPlayers().getFirst();
            var level = player.serverLevel();
            if (++ticks == 2) {
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.setNoGravity(true);
                player.connection.teleport(0, 106, 0, 0, 45);
                level.setDayTime(5400);
            }
            if (ticks < 16) return;
            if (phase <= 5) for (int i = 0; i < energy.size(); i++) {
                var power = energy.get(i).energyContainer;
                power.changeEnergy(power.getEnergyCapacity());
                var tank = tanks.get(i).tank;
                var fluid = tank.getFluidInTank(0);
                if (!fluid.isEmpty()) {
                    collected[i] += fluid.getAmount();
                    tank.setFluidInTank(0, FluidStack.empty());
                }
            }
            if (shot >= 0) { require(++wait < 1800, "Screenshot timeout " + shot); return; }
            wait = 0;
            if (++age > 600) {
                var m = phase <= 4 ? gas.stream().filter(g -> !g.isFormed()).findFirst().orElse(gas.getFirst()) : giant;
                var error = m.getMultiblockState().error;
                throw new AssertionError("Formation timeout " + phase + " " + m.getPos() + " " +
                        (error == null ? "no error" : error.getErrorInfo().getString() + " " + error.getPos()));
            }
            if (phase == 0) {
                for (int i = 0; i < 4; i++) gas.add(build(player, Lgc1Site.ID, controller(i), FRONTS[i]));
                advance();
            } else if (phase <= 4) {
                if (age < 20 || gas.stream().anyMatch(m -> !m.isFormed())) return;
                int i = phase-1;
                if (i == 0 && inputs.getFirst().getInventory().getStackInSlot(0).isEmpty()) {
                    String[] data = {"kubejs:overworld_data", "kubejs:nether_data", "kubejs:end_data", "gtceu:vacuum_freezer"};
                    for (var bus : inputs) {
                        for (int j = 0; j < data.length; j++) bus.getInventory().setStackInSlot(j,
                                new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation(data[j])), j == 3 ? 1 : 1 << j));
                        bus.getCircuitInventory().setStackInSlot(0, IntCircuitBehaviour.stack(1));
                    }
                    return;
                }
                var logic = gas.get(i).getRecipeLogic();
                if (collected[i] == 0 || !logic.isWorking() || logic.isWaiting()) {
                    require(age < 350, "Not working " + i + " " + logic.getStatus() + " " + logic.isWaiting()
                            + " " + logic.getProgress() + "/" + logic.getDuration() + " " + gas.get(i).getParts());
                    return;
                }
                checkGas(level, i);
                note("collected-" + FRONTS[i], collected[i]);
                look(player, CENTERS[i].above(6), FRONTS[i], 17, 10, 12);
                advance();
                shot = i;
            } else if (phase == 5 || phase == 8) {
                boolean loom = phase == 5;
                var pos = loom ? LOOM : GATE;
                if (age == 1) player.connection.teleport(pos.getX()+.5, pos.getY()+20, 20, 0, 0);
                if (age < 30) return;
                giant = build(player, loom ? CreateAggregation.ID : GateShell.ID, pos, loom ? Direction.WEST : Direction.EAST);
                advance();
            } else if (phase == 6 || phase == 9) {
                if (age < 32 || !giant.isFormed()) return;
                boolean loom = phase == 6;
                var front = loom ? Direction.WEST : Direction.EAST;
                note("formed-" + giant.getDefinition().getId(), List.of(FormedFacing.of(giant).getName(), giant.getParts().size()));
                require(FormedFacing.of(giant) == front, "Wrong giant orientation " + giant.getPos());
                checkGiant(giant, loom);
                look(player, loom ? LOOM.below(54).east(32) : GATE.above(87), front, loom ? 126 : 155, 23, 26);
                advance();
                shot = loom ? 4 : 5;
            } else if (phase == 7 || phase == 10) {
                boolean loom = phase == 7;
                look(player, loom ? LOOM.below(54).east(32) : GATE.above(87), Direction.EAST, 224, 31, 25);
                advance();
                shot = loom ? 6 : 7;
            } else if (phase == 11) {
                look(player, new BlockPos(0, 86, 0), Direction.SOUTH, 38, 9, 58);
                advance();
                shot = 8;
            } else done = true;
        } catch (Throwable ex) { fail(ex); }
    }
}
