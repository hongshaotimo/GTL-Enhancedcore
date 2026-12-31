package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.integration.jade.provider.ParallelProvider;
import com.gtl.enhancedcore.common.machine.LargeGasCollectorMachine;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;
import snownee.jade.api.BlockAccessor;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/** Loads only in a separate audit JAR. All test recipes live in one fresh, disposable server. */
@Mod("enhancedcore_audit")
public final class LargeGasCollectorChecks {
    private static final ResourceLocation ID = new ResourceLocation("gtceu:large_gas_collector");
    private static final BlockPos POS = new BlockPos(8, 80, 8);
    private static final int[][] SIZES = {{960, 600, 2}, {1280, 720, 3}, {640, 480, 2}};
    private final Map<String, Object> events = Collections.synchronizedMap(new LinkedHashMap<>());
    private final List<String> errors = Collections.synchronizedList(new ArrayList<>());
    private final List<FluidHatchPartMachine> tanks = new ArrayList<>();
    private final List<ItemBusPartMachine> buses = new ArrayList<>();
    private final Map<String, Long> before = new TreeMap<>();
    private final Map<String, Long> outputs = new TreeMap<>();
    private final Set<String> rotation = new LinkedHashSet<>();
    private final List<GTRecipe> recipes = new ArrayList<>();
    private LargeGasCollectorMachine machine;
    private EnergyHatchPartMachine power;
    private Path dir;
    private String run;
    private volatile boolean start, done, stopped;
    private volatile String request;
    private int client, frames, ticks, phase, age, viewport;
    private long drained, expectedEU, fullBatchEU;
    private boolean blocked;

    public LargeGasCollectorChecks() {
        if (!Boolean.getBoolean("gtl.gasChecks")) return;
        MinecraftForge.EVENT_BUS.addListener(this::client);
        MinecraftForge.EVENT_BUS.addListener(this::server);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
    }

    private void stopped(ServerStoppedEvent event) { stopped = true; }
    private void note(String name, Object value) {
        events.put(name, value);
        System.out.println("[gas-check] " + name + " " + value);
    }
    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
    private void failure(Throwable ex) {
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
                require(dir.getParent().getParent().endsWith("_work") && Files.isRegularFile(dir.resolve("gas.marker")), "Isolation");
                run = Files.readString(dir.resolve("gas.mode")).trim();
                require(run.matches("v[0-9]+"), "Run name");
                if (mc.screen instanceof com.gtl.enhancedcore.client.gui.ChangelogScreen) {
                    mc.screen.onClose();
                    return;
                }
                if (!(mc.screen instanceof TitleScreen)) return;
                String save = "collector-" + run;
                require(!Files.exists(dir.resolve("saves/" + save)) && mc.getConnection() == null, "New world only");
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                client++;
                mc.createWorldOpenFlows().createFreshLevel(save,
                        new LevelSettings("Gas collector", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261229L, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            } else if (client == 1 && mc.level != null && mc.player != null && mc.getSingleplayerServer() != null) {
                mc.setScreen(null);
                mc.options.pauseOnLostFocus = false;
                client++;
                start = true;
            } else if (client == 2 && !done && request != null) {
                String name = request;
                if (name.equals("gui") && mc.screen == null && ++frames < 65) return;
                if (name.equals("gui")) require(mc.screen != null, "Controller UI did not open");
                if (++frames < 15) return;
                shot(mc, name + (name.equals("gui") ? "-" + viewport : ""));
                frames = 0;
                if (name.equals("gui") && ++viewport < SIZES.length) {
                    int[] size = SIZES[viewport];
                    mc.options.guiScale().set(size[2]);
                    GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), size[0], size[1]);
                    GLFW.glfwPollEvents();
                    mc.resizeDisplay();
                    return;
                }
                if (mc.screen != null) mc.screen.onClose();
                request = null;
            } else if (client == 2 && done) {
                if (mc.screen != null) mc.screen.onClose();
                mc.options.guiScale().set(2);
                GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 960, 600);
                GLFW.glfwPollEvents();
                mc.resizeDisplay();
                mc.setScreen(new Tip());
                frames = 0;
                client++;
            } else if (client == 3 && ++frames > 16) {
                shot(mc, "tips");
                client++;
                mc.setScreen(null);
                mc.level.disconnect();
                mc.clearLevel();
                mc.setScreen(new TitleScreen());
            } else if (client == 4 && stopped) {
                Files.writeString(dir.resolve("gas-" + run + ".json"), new GsonBuilder().setPrettyPrinting().create().toJson(
                        Map.of("status", errors.isEmpty() ? "PASS" : "FAIL", "events", events, "errors", errors)));
                client++;
                mc.stop();
            }
        } catch (Throwable ex) {
            failure(ex);
            mc.stop();
        }
    }

    private void shot(Minecraft mc, String name) throws Exception {
        try (var img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            img.writeToFile(dir.resolve(name + "-" + run + ".png"));
        }
        note(name, List.of(mc.screen == null ? String.valueOf(mc.hitResult) : mc.screen.getClass().getName(),
                mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()));
    }

    private final class Tip extends Screen {
        private final ItemStack stack = ForgeRegistries.ITEMS.getValue(ID).getDefaultInstance();
        Tip() { super(Component.literal("Collector")); }
        @Override public boolean isPauseScreen() { return false; }
        @Override public void render(GuiGraphics g, int x, int y, float dt) {
            g.fillGradient(0, 0, width, height, 0x90172439, 0xd00a0e16);
            if (!events.containsKey("tooltip")) {
                var lines = getTooltipFromItem(minecraft, stack).stream().map(Component::getString).toList();
                note("tooltip", lines);
                String all = String.join(" ", lines).replaceAll("§.", "");
                if (!all.contains("20 条跨配方线程") || !all.contains("100000") || all.contains("隔离") ||
                        all.contains("跨配方类型") || all.contains("超级样板总成"))
                    failure(new AssertionError("Tooltip " + all));
            }
            g.renderTooltip(font, stack, 18, height / 2);
        }
    }

    private MetaMachine place(ServerPlayer player, BlockPos pos, BlockState state) {
        player.serverLevel().setBlockAndUpdate(pos, state);
        var result = MetaMachine.getMachine(player.serverLevel(), pos);
        if (result instanceof IMachineLife life) life.onMachinePlaced(player, ItemStack.EMPTY);
        if (result.hasFrontFacing()) result.setFrontFacing(Direction.NORTH);
        return result;
    }

    private void build(ServerPlayer player) {
        var level = player.serverLevel();
        var def = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(ID);
        var pattern = (BlockPatternAccessor) def.getPatternFactory().get();
        var cells = pattern.gtlEnhancedcore$getBlockMatches();
        var center = pattern.enhanced$getCenterOffset();
        var solid = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtceu:solid_machine_casing"));
        var cache = new IdentityHashMap<TraceabilityPredicate, List<BlockState>>();
        var ports = new ArrayList<BlockPos>();
        for (int z = 0; z < cells.length; z++) for (int y = 0; y < cells[z].length; y++) {
            for (int x = 0; x < cells[z][y].length; x++) {
                var rule = cells[z][y][x];
                if (rule.isAny()) continue;
                var pos = POS.offset(pattern.enhanced$chamberOffset(x - center[0], y - center[1], z - center[4],
                        Direction.NORTH, Direction.NORTH, false));
                if (pos.equals(POS)) continue;
                var states = cache.computeIfAbsent(rule, r -> Stream.concat(r.common.stream(), r.limited.stream())
                        .filter(s -> s.candidates != null).flatMap(s -> Arrays.stream(s.candidates.get()))
                        .map(s -> s.getBlockState()).toList());
                BlockState block = states.getFirst();
                if (states.size() > 1 && states.stream().anyMatch(s -> s.is(solid))) {
                    ports.add(pos);
                    block = solid.defaultBlockState();
                }
                level.setBlock(pos, block, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
        note("shell", List.of(cells[0][0].length, cells[0].length, cells.length, ports.size()));
        require(ports.size() >= 10, "Too few ports");
        place(player, ports.get(0), GTMachines.AUTO_MAINTENANCE_HATCH.defaultBlockState());
        power = (EnergyHatchPartMachine) place(player, ports.get(1), GTMachines.ENERGY_INPUT_HATCH[7].defaultBlockState());
        for (int i = 2; i < 4; i++)
            buses.add((ItemBusPartMachine) place(player, ports.get(i), GTMachines.ITEM_IMPORT_BUS[7].defaultBlockState()));
        for (int i = 4; i < 10; i++)
            tanks.add((FluidHatchPartMachine) place(player, ports.get(i), GTMachines.FLUID_EXPORT_HATCH[7].defaultBlockState()));
        machine = (LargeGasCollectorMachine) place(player, POS, def.defaultBlockState());
        recipes.addAll(level.getRecipeManager().getAllRecipesFor(machine.getRecipeType()));
        recipes.sort(Comparator.comparing(r -> r.id.toString()));
        note("recipes", recipes.stream().map(r -> List.of(r.id.toString(), r.duration, RecipeHelper.getInputEUt(r), fluids(r))).toList());
        require(recipes.size() == 6, "Expected the six live recipes");
    }

    private static Map<String, Long> fluids(GTRecipe recipe) {
        var result = new TreeMap<String, Long>();
        for (var out : recipe.getOutputContents(FluidRecipeCapability.CAP)) {
            var fluid = FluidRecipeCapability.CAP.of(out.content);
            result.merge(ForgeRegistries.FLUIDS.getKey(fluid.getStacks()[0].getFluid()).toString(), fluid.getAmount(), Long::sum);
        }
        return result;
    }

    private Map<String, Long> contents() {
        var result = new TreeMap<String, Long>();
        for (var hatch : tanks) {
            var f = hatch.tank.getFluidInTank(0);
            if (!f.isEmpty()) result.merge(ForgeRegistries.FLUIDS.getKey(f.getFluid()).toString(), f.getAmount(), Long::sum);
        }
        return result;
    }

    private void fill(int index, long space) {
        var tank = tanks.get(index).tank;
        var fluid = FluidRecipeCapability.CAP.of(recipes.get(index).getOutputContents(FluidRecipeCapability.CAP).getFirst().content);
        long volume = tank.getTankCapacity(0) - space;
        require(volume > 0, "Hatch capacity " + tank.getTankCapacity(0));
        tank.setFluidInTank(0, FluidStack.create(fluid.getStacks()[0].getFluid(), volume));
    }

    private void load() {
        require(machine.getParts().containsAll(buses) && machine.getParts().containsAll(tanks) && machine.getParts().contains(power), "Ports");
        var logic = machine.getRecipeLogic();
        require(machine.getMaxParallel() == 100000 && logic.getMultipleThreads() == 20, "Limits");
        require(!IvBuffers.targetController(machine) && !IvMachineScope.crossRecipeEnabled(machine), "Unexpected IV mode");
        note("controller", List.of(machine.getClass().getName(), logic.getClass().getName(), machine.getOverclockVoltage(),
                machine.getMaxParallel(), logic.getMultipleThreads(), machine.getParts().size(), IvBuffers.targetController(machine)));
        for (int i = 0; i < recipes.size(); i++) {
            var recipe = recipes.get(i);
            var result = fluids(recipe);
            require(result.size() == 1 && result.containsValue(100000L), "Unexpected recipe " + recipe.id);
            outputs.putAll(result);
            expectedEU += RecipeHelper.getInputEUt(recipe) * recipe.duration;
            fill(i, 100000);
        }
        before.putAll(contents());
        var input = buses.getFirst();
        String[] data = {"kubejs:overworld_data", "kubejs:nether_data", "kubejs:end_data", "gtceu:vacuum_freezer"};
        for (int i = 0; i < data.length; i++)
            input.getInventory().setStackInSlot(i, new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation(data[i])), i == 3 ? 1 : 1 << i));
        input.getCircuitInventory().setStackInSlot(0, IntCircuitBehaviour.stack(1));
        note("inputs", inputs());
        power.energyContainer.changeEnergy(power.energyContainer.getEnergyCapacity());
    }

    private List<String> inputs() {
        var bus = buses.getFirst();
        var items = new ArrayList<String>();
        for (int i = 0; i < 4; i++) items.add(bus.getInventory().getStackInSlot(i).toString());
        items.add(bus.getCircuitInventory().getStackInSlot(0).toString());
        return items;
    }

    private void display(ServerPlayer p, long actual) {
        var lines = new ArrayList<Component>();
        machine.addDisplayText(lines);
        note("display-" + actual, lines.stream().map(Component::getString).toList());
        var tag = new CompoundTag();
        var accessor = (BlockAccessor) Proxy.newProxyInstance(BlockAccessor.class.getClassLoader(),
                new Class<?>[]{BlockAccessor.class}, (proxy, method, args) -> p.serverLevel().getBlockEntity(POS));
        new ParallelProvider().appendServerData(tag, accessor);
        var data = tag.getCompound("gtladditions:parallel");
        note("jade-" + actual, data.toString());
        require(data.getLong("threads") == 20 && data.getLong("base") == 100000 && data.getInt("processes") == 1
                && Arrays.equals(data.getLongArray("actual"), new long[]{0, actual}), "Incorrect Jade count " + data);
    }

    private void inputsForBoundary() {
        for (var tank : tanks) tank.tank.setFluidInTank(0, FluidStack.empty());
        var bus = buses.getFirst();
        bus.getCircuitInventory().setStackInSlot(0, ItemStack.EMPTY);
        var items = List.of(Items.APPLE, Items.CARROT, Items.POTATO, Items.PAPER, Items.STICK, Items.BRICK, Items.SAND,
                Items.DIRT, Items.COBBLESTONE, Items.CLAY, Items.IRON_INGOT, Items.GOLD_INGOT, Items.COAL, Items.DIAMOND,
                Items.EMERALD, Items.FLINT, Items.COPPER_INGOT, Items.REDSTONE, Items.FEATHER, Items.SNOWBALL, Items.BONE);
        var type = machine.getRecipeType();
        int slot = 0;
        for (var input : buses) for (int i = 0; i < input.getInventory().getSlots() && slot < items.size(); i++, slot++) {
            var item = items.get(slot);
            var test = GTRecipeBuilder.of(new ResourceLocation("enhancedcore_audit", "gas_" + slot), type)
                    .inputItems(item).outputFluids(FluidStack.create(Fluids.WATER, 1)).EUt(32).duration(20).buildRawRecipe();
            require(type.getLookup().addRecipe(test), "Test recipe " + slot);
            input.getInventory().setStackInSlot(i, new ItemStack(item));
        }
        require(slot == 21, "Need 21 slots");
    }

    private int remaining() {
        int remaining = 0;
        for (var bus : buses) for (int i = 0; i < bus.getInventory().getSlots(); i++)
            remaining += bus.getInventory().getStackInSlot(i).getCount();
        return remaining;
    }

    private void next() { age = 0; phase++; }

    private void server(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !start || done || event.getServer().getPlayerList().getPlayers().isEmpty()) return;
        try {
            var p = event.getServer().getPlayerList().getPlayers().getFirst();
            if (++ticks == 2) {
                p.getAbilities().flying = true;
                p.onUpdateAbilities();
                p.connection.teleport(8.5, 80, 5, 0, 18);
                p.setNoGravity(true);
            }
            if (ticks < 12) return;
            if (machine == null) { build(p); return; }
            var logic = machine.getRecipeLogic();
            require(++age < 500, "Timeout " + phase + " formed " + machine.isFormed() + " " + machine.getMultiblockState().error +
                    " logic " + logic.getStatus() + " " + logic.getRecipeStatus() + " " + logic.getProgress() + "/" + logic.getDuration() +
                    " " + inputs() + " " + contents() + " " + machine.getParts());
            if (phase == 0) {
                if (!machine.isFormed() || age < 16) return;
                load();
                next();
                return;
            }
            var energy = power.energyContainer;
            drained += energy.getEnergyCapacity() - energy.getEnergyStored();
            energy.changeEnergy(energy.getEnergyCapacity());
            if (phase == 1 && logic.isWorking()) {
                var batch = logic.getLastRecipe();
                note("batch", List.of(fluids(batch), logic.getDuration(), RecipeHelper.getInputEUt(batch), expectedEU));
                require(fluids(batch).equals(outputs) && outputs.size() == 6, "All gases in one batch");
                display(p, 6);
                request = "jade";
                next();
            } else if (phase == 2) {
                if (age == 1) fill(0, 0);
                if (age < 60 || !logic.isWaiting() || request != null) return;
                var held = contents();
                fill(0, 100000);
                require(contents().equals(before) && inputs().equals(events.get("inputs")), "Premature output or input loss");
                note("blocked", List.of(held, drained, age));
                blocked = true;
                next();
            } else if (phase == 3 && !contents().equals(before)) {
                var delta = contents();
                before.forEach((key, value) -> delta.merge(key, -value, Long::sum));
                note("delivered", List.of(delta, inputs(), drained));
                require(blocked && inputs().equals(events.get("inputs")) && delta.equals(outputs), "Output or catalyst mismatch");
                require(drained == expectedEU, "Energy " + expectedEU + " vs " + drained);
                for (var tank : tanks) tank.tank.setFluidInTank(0, FluidStack.empty());
                drained = 0;
                next();
            } else if (phase == 4 && logic.isWorking()) {
                var batch = logic.getLastRecipe();
                fullBatchEU = RecipeHelper.getInputEUt(batch) * logic.getDuration();
                note("emptyHatches", List.of(fluids(batch), logic.getDuration(), RecipeHelper.getInputEUt(batch), fullBatchEU));
                outputs.replaceAll((key, amount) -> amount * 10);
                require(fluids(batch).equals(outputs), "Empty hatches should accept all six gases");
                display(p, 60);
                var hit = new BlockHitResult(Vec3.atCenterOf(POS).add(0, 0, -0.5), Direction.NORTH, POS, false);
                p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
                request = "gui";
                next();
            } else if (phase == 5 && !contents().isEmpty() && request == null) {
                note("fullDelivery", List.of(contents(), inputs(), drained));
                require(contents().equals(outputs) && inputs().equals(events.get("inputs")) && drained == fullBatchEU,
                        "Empty-hatch delivery, catalyst or power mismatch");
                for (int i = 1; i < tanks.size(); i++) {
                    var tank = tanks.get(i).tank;
                    tank.setFluidInTank(0, FluidStack.create(Fluids.WATER, tank.getTankCapacity(0)));
                }
                tanks.getFirst().tank.setFluidInTank(0, FluidStack.empty());
                next();
            } else if (phase == 6 && !tanks.getFirst().tank.getFluidInTank(0).isEmpty()) {
                var stack = tanks.getFirst().tank.getFluidInTank(0);
                String gas = ForgeRegistries.FLUIDS.getKey(stack.getFluid()).toString();
                require(stack.getAmount() == 1_000_000 && outputs.containsKey(gas) && rotation.add(gas),
                        "One free hatch, expected a new gas after " + rotation + ", got " + gas + " " + stack.getAmount());
                tanks.getFirst().tank.setFluidInTank(0, FluidStack.empty());
                if (rotation.size() < outputs.size()) return;
                note("singleHatchRotation", List.copyOf(rotation));
                require(inputs().equals(events.get("inputs")), "Lost a catalyst during rotation");
                inputsForBoundary();
                drained = 0;
                next();
            } else if (phase == 7 && logic.isWorking() && remaining() < 21) {
                note("first", List.of(remaining(), fluids(logic.getLastRecipe())));
                require(remaining() == 1 && fluids(logic.getLastRecipe()).equals(Map.of("minecraft:water", 20L)), "20 of 21");
                display(p, 20);
                next();
            } else if (phase == 8 && logic.isWorking() && remaining() == 0) {
                note("second", List.of(remaining(), fluids(logic.getLastRecipe()), contents()));
                require(contents().equals(Map.of("minecraft:water", 20L)) &&
                        logic.getLastRecipe().data.getLong("gtlcore:actual_parallels") == 1, "21st waited");
                next();
            } else if (phase == 9 && contents().equals(Map.of("minecraft:water", 21L))) {
                note("boundaryReceipt", List.of(remaining(), contents(), drained));
                require(remaining() == 0 && drained == 21L * 32 * 20, "Two payments");
                var type = machine.getRecipeType();
                var test = GTRecipeBuilder.of(new ResourceLocation("enhancedcore_audit:gas_limit"), type)
                        .notConsumable(new ItemStack(Items.CLAY_BALL)).outputFluids(FluidStack.create(Fluids.WATER, 1))
                        .EUt(1).duration(20).buildRawRecipe();
                require(type.getLookup().addRecipe(test), "Parallel test");
                buses.getFirst().getInventory().setStackInSlot(0, new ItemStack(Items.CLAY_BALL));
                drained = 0;
                next();
            } else if (phase == 10 && logic.isWorking()) {
                display(p, 100000);
                require(fluids(logic.getLastRecipe()).equals(Map.of("minecraft:water", 100000L)) && remaining() == 1, "Per-recipe ceiling");
                buses.getFirst().getInventory().setStackInSlot(0, ItemStack.EMPTY);
                next();
            } else if (phase == 11 && contents().equals(Map.of("minecraft:water", 100021L))) {
                note("ceilingReceipt", List.of(contents(), drained));
                require(drained == 2_000_000L && viewport == 3, "Parallel receipt and screenshots");
                done = true;
            }
        } catch (Throwable ex) { failure(ex); }
    }
}
