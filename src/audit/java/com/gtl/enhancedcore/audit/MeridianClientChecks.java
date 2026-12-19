package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoCategory;
import com.gtl.enhancedcore.client.preview.LazyMultiblockPreviewWidget;
import com.gtl.enhancedcore.client.preview.PreviewPageAccess;
import com.lowdragmc.lowdraglib.jei.ModularWrapper;
import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import org.gtlcore.gtlcore.common.data.GTLMachines;
import org.gtlcore.gtlcore.common.data.GTLMaterials;
import net.minecraft.world.item.crafting.Ingredient;
import com.gtl.enhancedcore.common.machine.MeridianClock;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.MeridianShell;
import com.gtl.enhancedcore.common.structure.StructureData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/** Disposable-world verification of the reobfuscated Meridian-2 runtime. */
@Mod("enhancedcore_audit")
public final class MeridianClientChecks {
    private static final BlockPos CONTROLLER = new BlockPos(0, 64, -92);
    private static final BlockPos CENTER = CONTROLLER.offset(0, 77, 92);
    private static final String WORLD = "meridian-fixture";
    private final Field clock;
    private final boolean live = Boolean.getBoolean("gtl.meridian.real");
    private com.gtladd.gtladditions.common.machine.multiblock.controller.SpaceInfinityIntegratedOreProcessor serverMachine;
    private FluidHatchPartMachine fuel;
    private ItemBusPartMachine output;
    private ItemBusPartMachine input;
    private java.util.List<net.minecraft.world.item.ItemStack> ingredients;
    private volatile long fuelRemaining;
    private volatile BlockPos inputPort;
    private final boolean tuned = Boolean.getBoolean("gtl.meridian.tuned");
    private int lastCount;
    private volatile boolean produced, serverWorking;
    private volatile long serverClock;
    private long initialClock;
    private final ModelReadiness model = new ModelReadiness(MeridianShell.NAME);
    private int stage, age;
    private volatile int fixedProgress = -1;
    private volatile boolean northBuilt;
    private CompletableFuture<Void> operation;
    private String camera;
    private LazyMultiblockPreviewWidget lazyPreview;
    private PatternPreviewWidget preview;
    private final long[] frameTimes = new long[240];
    private int frameCount;
    private long previousFrame;

    public MeridianClientChecks() throws ReflectiveOperationException {
        clock = MeridianClock.class.getDeclaredField("start");
        clock.setAccessible(true);
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::render);
        MinecraftForge.EVENT_BUS.addListener(this::supply);
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || stage < 0 || !Boolean.getBoolean("gtl.meridian.audit")) return;
        var mc = Minecraft.getInstance();
        Path target = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        try {
            require(target.startsWith(Path.of("C:/IDEA/GTL-Enhancedcore/_work/meridian-20261215"))
                    && Files.isRegularFile(target.resolve("meridian.marker")), "Isolated instance only");
            if (stage == 0) {
                if (mc.getOverlay() != null || mc.screen == null) return;
                if (Boolean.getBoolean("gtl.meridian.original")) {
                    require(!MeridianShell.enabled() && !clientReady(), "Unexpected replacement resources");
                    var def = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(MeridianShell.ID);
                    var shape = def.getMatchingShapes().getFirst().getBlocks();
                    require(shape.length == 57 && shape[0].length == 66 && shape[0][0].length == 45, "Native ADD preview");
                    Files.writeString(target.resolve("meridian.json"), "{\"status\":\"PASS\",\"scope\":\"native ADD 57x66x45, Meridian disabled\"}");
                    stage = -1;
                    mc.stop();
                    return;
                }
                require(!Files.exists(target.resolve("saves").resolve(WORLD)), "Fresh fixture only");
                mc.createWorldOpenFlows().createFreshLevel(WORLD, new LevelSettings(WORLD, GameType.CREATIVE, false,
                                Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1213L, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                stage++;
                return;
            }
            if (mc.player == null || mc.getOverlay() != null) return;
            if (stage == 1) {
                model.prefetch(MeridianShell.ID);
                if (!model.uploaded()) return;
                require(clientReady(), "Meridian GLSL/SHM1 did not load");
                mc.setScreen(null);
                mc.options.hideGui = true;
                server(mc, this::build);
                stage++;
            }
            if (operation != null) {
                if (!operation.isDone()) return;
                operation.join();
                operation = null;
            }
            if (stage == 2 && !model.submitted()) return;
            if (++age > 2400) throw new AssertionError("Timed out at stage " + stage);
            var machine = MetaMachine.getMachine(mc.level, CONTROLLER);
            var volumes = DraconicVolumes.of(mc.level);
            boolean ready = machine instanceof MultiblockControllerMachine press && press.isFormed()
                    && volumes.meridians().length == 1 && volumes.meridians()[0].layout() != null;
            if (live) { nativeSteps(mc, target, ready, machine); return; }
            switch (stage) {
                case 2 -> {
                    if (!northBuilt || !ready || age < 100) return;
                    require(volumes.meridians()[0].layout().placement().origin().equals(CENTER), "Client center alignment");
                    require(!mc.level.noCollision(new AABB(CENTER.below(5)).deflate(.02)), "Client shell collision");
                    require(mc.level.noCollision(new AABB(CENTER).deflate(.02)), "Client dynamic center");
                    System.out.println("MERIDIAN idle frame intervals median/p95=" + frameSummary());
                    frameCount = 0;
                    previousFrame = 0;
                    shot(mc, target, "01-standby-overview");
                    server(mc, player -> player.connection.teleport(inputPort.getX()+.5, inputPort.getY()+.5-player.getEyeHeight(), inputPort.getZ()-3.5, 0, 0));
                    step();
                }
                case 3 -> {
                    if (age < 40) return;
                    var ray = mc.player.pick(5, 1, false);
                    require(ray instanceof net.minecraft.world.phys.BlockHitResult hit && hit.getBlockPos().equals(inputPort)
                            && hit.getDirection() == Direction.NORTH, "Input face obstructed " + ray);
                    mc.options.hideGui = false;
                    mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, (net.minecraft.world.phys.BlockHitResult) ray);
                    stage = 30;
                    age = 0;
                }
                case 30 -> {
                    if (age < 22) return;
                    require(mc.screen != null && mc.player.containerMenu != mc.player.inventoryMenu, "Open real input bus");
                    shot(mc, target, "00-hatch");
                    mc.player.closeContainer();
                    mc.options.hideGui = true;
                    server(mc, player -> player.connection.teleport(98.5, 157, -56, -10, 5));
                    fixedProgress = 112;
                    stage = 4;
                    age = 0;
                }
                case 4 -> {
                    if (age < 18) return;
                    shot(mc, target, "02-mining");
                    server(mc, player -> player.connection.teleport(-98.5, 157, -56, 10, 5));
                    fixedProgress = 47;
                    step();
                }
                case 5 -> {
                    if (age < 18) return;
                    shot(mc, target, "03-orbit");
                    server(mc, player -> player.connection.teleport(93.5, 127, -66, -13, 6));
                    fixedProgress = 204;
                    step();
                }
                case 6 -> {
                    if (age < 18) return;
                    shot(mc, target, "04-smelting");
                    fixedProgress = 111;
                    server(mc, player -> player.connection.teleport(.5, 205, -300, 0, 10));
                    step();
                }
                case 7 -> {
                    if (age < 65) return;
                    shot(mc, target, "05-active-far");
                    System.out.println("MERIDIAN gameplay frame intervals median/p95=" + frameSummary());
                    fixedProgress = -1;
                    server(mc, player -> {
                        if (Boolean.getBoolean("gtl.meridian.rotate")) {
                            var controller = (MultiblockControllerMachine) MetaMachine.getMachine(player.serverLevel(), CONTROLLER);
                            verifyOrientations(controller);
                        }
                        player.serverLevel().removeBlock(CONTROLLER, false);
                    });
                    step();
                }
                case 8 -> {
                    if (volumes.meridians().length != 0 || age < 70) return;
                    shot(mc, target, "06-disassembled");
                    mc.options.hideGui = false;
                    openJei();
                    step();
                }
                case 9 -> {
                    if (preview == null && lazyPreview != null) preview = lazyPreview.readyTransferWidget();
                    if (preview == null || age < 160 || preview.getPreviewControls().scene().getRenderer().isCompiling()) return;
                    var scene = preview.getPreviewControls().scene();
                    var world = ((PreviewPageAccess) preview).enhanced$previewWorld();
                    var retained = scene.getCore();
                    require(retained.stream().anyMatch(pos -> MetaMachine.getMachine(world, pos) instanceof MultiblockControllerMachine),
                            "JEI controller missing in intact structure");
                    var base = retained.stream().map(pos -> MetaMachine.getMachine(world, pos))
                            .filter(MultiblockControllerMachine.class::isInstance).map(MultiblockControllerMachine.class::cast)
                            .findFirst().orElseThrow();
                    require(base.getDefinition().getId().equals(MeridianShell.ID), "Actual ADD Meridian JEI page");
                    require(((com.gtl.enhancedcore.client.preview.FormedMachinePreview.SceneAccess)scene.getRenderer()).enhanced$modelClearance() == 59, "Installation clearance");
                    require(retained.size() == 39690, "JEI must keep all real blocks: " + retained.size());
                    System.out.println("MERIDIAN JEI actual scene ready, retained render positions=" + retained.size());
                    shot(mc, target, "07-jei");
                    Files.writeString(target.resolve("meridian.json"), "{\"status\":\"PASS\",\"scope\":\"north auto-build, four-facing mirror basis, collision, pinned frames, disassembly, actual JEI\"}");
                    stage = -1;
                    mc.stop();
                }
                default -> { }
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            stage = -1;
            mc.stop();
        }
    }

    private void render(TickEvent.RenderTickEvent event) {
        if (stage == 1 && event.phase == TickEvent.Phase.START && Minecraft.getInstance().level != null
                && Boolean.getBoolean("gtl.meridian.audit")) model.prefetch(MeridianShell.ID);
        if (live || stage < 2 || !Boolean.getBoolean("gtl.meridian.audit")) return;
        if (event.phase == TickEvent.Phase.END) {
            if ((stage == 7 && age > 20 || stage == 2 && northBuilt && age > 50) && frameCount < frameTimes.length) {
                long now = System.nanoTime();
                if (previousFrame != 0) frameTimes[frameCount++] = now - previousFrame;
                previousFrame = now;
            }
            return;
        }
        var level = Minecraft.getInstance().level;
        if (level == null || !(MetaMachine.getMachine(level, CONTROLLER) instanceof MultiblockControllerMachine machine)) return;
        try {
            if (fixedProgress >= 0) clock.setLong(((MeridianClock.Access) machine).enhanced$meridianClock(), level.getGameTime() - fixedProgress);
            else if (stage >= 3) clock.setLong(((MeridianClock.Access) machine).enhanced$meridianClock(), MeridianClock.IDLE);
        } catch (IllegalAccessException exception) { throw new IllegalStateException(exception); }
    }

    private void build(ServerPlayer player) {
        var world = player.serverLevel();
        world.setDayTime(4000);
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, world.getServer());
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.connection.teleport(.5, 205, -300, 0, 10);
        var def = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(MeridianShell.ID);
        world.setBlockAndUpdate(CONTROLLER, def.defaultBlockState());
        var machine = (MultiblockControllerMachine) MetaMachine.getMachine(world, CONTROLLER);
        var facingLock = machine.getPatternLock();
        facingLock.lock();
        try {
            if (machine.getFrontFacing() != Direction.NORTH) machine.setFrontFacing(Direction.NORTH);
        } finally { facingLock.unlock(); }
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) world.setChunkForced(x, z, true);
        var shape = def.getMatchingShapes().getFirst().getBlocks();
        var grid = ((com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor) machine.getPattern()).gtlEnhancedcore$getBlockMatches();
        require(shape.length == 275 && shape[0].length == 64 && shape[0][0].length == 134, "JEI shape [x][y][z]");
        require(grid.length == 134 && grid[0].length == 64 && grid[0][0].length == 275, "Live pattern dimensions " + grid.length + "x" + grid[0].length + "x" + grid[0][0].length);
        AdvancedBlockPattern.getAdvancedBlockPattern(machine.getPattern()).autoBuild(player, machine.getMultiblockState(),
                new UltimateTerminalBehavior.AutoBuildSetting());
        System.out.println("MERIDIAN auto-build returned");
        var types = ((com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine)machine).getRecipeTypes();
        for (var type:types) System.out.println("MERIDIAN native recipe type " + type.registryName);
        var ports = new java.util.ArrayList<BlockPos>();
        try (var resource = StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/" + MeridianShell.NAME + ".pattern.gz")) {
            int[] slice = {133};
            StructureData.read(resource).forEachAisle(rows -> {
                for (int y=0; y<rows.length; y++) for(int x=0; x<rows[y].length(); x++) if (rows[y].charAt(x)=='#')
                    ports.add(CONTROLLER.offset(137-x,y-4,slice[0]));
                slice[0]--;
            });
        } catch (Exception e) { throw new IllegalStateException(e); }
        var port = ports.getFirst();
        inputPort = port;
        input = (ItemBusPartMachine) part(world, port, highest(GTMachines.ITEM_IMPORT_BUS));
        if (live) {
            part(world, ports.get(2), GTRegistries.MACHINES.get(new net.minecraft.resources.ResourceLocation("gtceu:iv_16384a_laser_target_hatch")));
            output = (ItemBusPartMachine)part(world, ports.get(3), highest(GTMachines.ITEM_EXPORT_BUS));
            if (tuned) {
                var spectral = GTRegistries.MACHINES.get(new net.minecraft.resources.ResourceLocation("gtladditions:spectral_analysis_hatch"));
                var hatch = (com.gtladd.gtladditions.common.machine.hatch.OreProcessorHatch) part(world, ports.get(5), spectral);
                int shift = 16;
                for (String key : new String[]{"red", "green", "blue"}) {
                    try {
                        var field = hatch.getClass().getDeclaredField(key);
                        field.setAccessible(true);
                        field.setInt(hatch, (hatch.getColor() >> shift) & 255);
                    } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
                    shift -= 8;
                }
                require(hatch.getMatchAll(), "Perfect tuning");
                System.out.println("MERIDIAN installed perfectly tuned spectral analysis hatch");
            }
            fuel = (FluidHatchPartMachine)part(world, ports.get(4), highest(GTLMachines.HUGE_FLUID_IMPORT_HATCH));
        }
        var lock = machine.getPatternLock();
        lock.lock();
        try {
            if (machine.isFormed()) machine.onStructureInvalid();
            if (!machine.checkPattern()) {
                var error=machine.getMultiblockState().error;
                throw new AssertionError("North structure predicate: " + error.getErrorInfo().getString() + " at " + error.getPos());
            }
            machine.onStructureFormed();
        } finally { lock.unlock(); }
        var volumes = DraconicVolumes.of(world);
        volumes.update();
        require(MeridianShell.placement(machine).origin().equals(CENTER), "Server center alignment");
        require(machine.getParts().stream().anyMatch(part -> ((MetaMachine)part).getPos().equals(port)), "Physical item import bus bound at " + port);
        int[] counts = new int[2], slice = {133};
        try (var resource = StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/" + MeridianShell.NAME + ".pattern.gz")) {
            StructureData.read(resource).forEachAisle(rows -> {
                for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++) {
                    char cell = rows[y].charAt(x);
                    if (cell == ' ') continue;
                    var pos = CONTROLLER.offset(137-x, y-4, slice[0]);
                    var state = world.getBlockState(pos);
                    require(!state.isAir(), "Auto-build missing cell " + pos);
                    require(!volumes.hidden(pos.asLong(), state) && volumes.collision(pos,state)==null, "Real block not altered " + pos);
                    counts[0]++;
                    if (cell == '#') counts[1]++;
                }
                slice[0]--;
            });
        } catch (Exception e) { throw new IllegalStateException(e); }
        require(counts[0] == 39690 && counts[1] == 220, java.util.Arrays.toString(counts));
        var hullCell=CENTER.below(5);
        require(world.isEmptyBlock(hullCell) && !world.noCollision(new AABB(hullCell).deflate(.02)), "Static shell collides in air");
        require(world.noCollision(new AABB(CENTER).deflate(.02)), "Dynamic center remains passable");
        if (!live) {
            for (var turn : Rotation.values()) for (boolean flip : new boolean[]{false, true}) {
                Direction facing = turn.rotate(Direction.NORTH);
                machine.setFrontFacing(facing);
                machine.setFlipped(flip);
                var placement = MeridianShell.placement(machine);
                var expectedCenter = CONTROLLER.above(77).relative(facing.getOpposite(), 92);
                require(placement.origin().equals(expectedCenter), "Work center " + facing + " mirror=" + flip);
                var expectedX = new BlockPos(flip ? -1 : 1, 0, 0).rotate(turn);
                require(placement.x().equals(expectedX) && placement.y().equals(new BlockPos(0, 1, 0))
                        && placement.z().equals(new BlockPos(0, 0, 1).rotate(turn)), "Basis " + facing + " mirror=" + flip);
            }
            machine.setFrontFacing(Direction.NORTH);
            machine.setFlipped(false);
            System.out.println("MERIDIAN all four front facings and both mirror bases verified");
        }
        System.out.println("MERIDIAN formed and validated unmasked blocks, static shell and 220 ports " + java.util.Arrays.toString(counts));
        if (live) {
            serverMachine = (com.gtladd.gtladditions.common.machine.multiblock.controller.SpaceInfinityIntegratedOreProcessor)machine;
            require(serverMachine.getParts().size() >= 4, "All four work IOs bound: " + serverMachine.getParts().stream().map(part -> ((MetaMachine)part).getDefinition().getId()).toList());
            var recipes = world.getRecipeManager().getAllRecipesFor(types[0]);
            var recipe = recipes.stream().filter(r -> r.duration >= 40 && r.duration <= 1600 && r.inputs.get(ItemRecipeCapability.CAP) != null)
                    .filter(r -> r.inputs.get(ItemRecipeCapability.CAP).stream().allMatch(c -> c.content instanceof Ingredient i && i.getItems().length > 0))
                    .max(java.util.Comparator.comparingInt(r -> r.duration)).orElseThrow(() -> new AssertionError("No compatible native space recipe: " + recipes.size()));
            ingredients = recipe.inputs.get(ItemRecipeCapability.CAP).stream().map(c -> {
                var i=(Ingredient)c.content;
                var stack=i.getItems()[0].copy();
                stack.setCount(i instanceof SizedIngredient sized ? sized.getAmount() : 1);
                return stack;
            }).toList();
            recipe.outputs.get(ItemRecipeCapability.CAP).forEach(c -> System.out.println("MERIDIAN recipe output " + c.content + " chance=" + c.chance));
            System.out.println("MERIDIAN native recipe " + recipe.id + " with " + ingredients + ", duration " + recipe.duration);
        }
        northBuilt = true;
    }

    // Rotate independent copies of the north auto-build result, not the placement under test.
    private static void verifyOrientations(MultiblockControllerMachine machine) {
        var world = machine.getLevel();
        var lock = machine.getPatternLock();
        lock.lock();
        try (var stream = StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/" + MeridianShell.NAME + ".pattern.gz")) {
            if (machine.isFormed()) machine.onStructureInvalid();
            var cells = new java.util.HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
            int[] depth = {133};
            StructureData.read(stream).forEachAisle(rows -> {
                for (int y=0; y<rows.length; y++) for (int x=0; x<rows[y].length(); x++) {
                    char c = rows[y].charAt(x);
                    if (c == ' ' || c == '@') continue;
                    var delta = new BlockPos(137-x, y-4, depth[0]);
                    cells.put(delta, world.getBlockState(CONTROLLER.offset(delta)));
                }
                depth[0]--;
            });
            require(cells.size() == 39689, "Independent block inventory");
            var placed = new java.util.ArrayList<BlockPos>();
            for (var turn : Rotation.values()) for (boolean flip : new boolean[]{false, true}) {
                var front = turn.rotate(Direction.NORTH);
                if (machine.getFrontFacing() != front) machine.setFrontFacing(front);
                machine.setFlipped(flip);
                for (var entry : cells.entrySet()) {
                    var d = entry.getKey();
                    if (flip) d = new BlockPos(-d.getX(), d.getY(), d.getZ());
                    var pos = CONTROLLER.offset(d.rotate(turn));
                    world.setBlock(pos, entry.getValue(), 18);
                    placed.add(pos);
                }
                require(machine.getPattern().checkPatternAt(machine.getMultiblockState(), CONTROLLER, front,
                        machine.getUpwardsFacing(), flip, false), "Physical pattern " + front + " mirror=" + flip);
                machine.onStructureFormed();
                var volumes = DraconicVolumes.of(world);
                volumes.update();
                var p = MeridianShell.placement(machine);
                var center = CONTROLLER.above(77).relative(front.getOpposite(), 92);
                require(machine.isFormed() && p.origin().equals(center), "Oriented formation " + front);
                require(!world.noCollision(new AABB(center.below(5)).deflate(.02)), "Oriented shell " + front);
                require(world.noCollision(new AABB(center).deflate(.02)), "Oriented free center " + front);
                System.out.println("MERIDIAN oriented formation " + front + " mirror=" + flip + " bounds=" + MeridianShell.bounds(p));
                machine.onStructureInvalid();
                for (var pos : placed) world.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 18);
                placed.clear();
            }
            cells.forEach((d, st) -> world.setBlock(CONTROLLER.offset(d), st, 18));
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        finally { lock.unlock(); }
    }

    private static MetaMachine part(Level world, BlockPos pos, MachineDefinition def) {
        world.setBlockAndUpdate(pos, def.defaultBlockState());
        var part=MetaMachine.getMachine(world,pos);
        part.setFrontFacing(Direction.NORTH);
        return part;
    }

    private static MachineDefinition highest(MachineDefinition[] variants) {
        for (int i=variants.length-1;i>=0;i--) if (variants[i]!=null) return variants[i];
        throw new AssertionError("Missing machine part");
    }

    private void supply(TickEvent.LevelTickEvent event) {
        if (!live || event.phase != TickEvent.Phase.END || serverMachine == null || event.level != serverMachine.getLevel()) return;
        boolean working=serverMachine.getRecipeLogic().isWorking();
        if (working && !serverWorking) System.out.println("MERIDIAN server active native status");
        serverWorking=working;
        serverClock=((MeridianClock.Access)(MetaMachine)serverMachine).enhanced$meridianClock().start();
        var energy = serverMachine.getEnergyContainer();
        energy.addEnergy(1_000_000_000L);
        var inv=output.getInventory();
        int count = 0;
        for (int i=0; i<inv.getSlots(); i++) count += inv.getStackInSlot(i).getCount();
        if (count != lastCount) {
            System.out.println("MERIDIAN actual item count=" + count + " perfect=" + tuned);
            for (int i=0; i<inv.getSlots(); i++) if (!inv.getStackInSlot(i).isEmpty())
                System.out.println("MERIDIAN output " + inv.getStackInSlot(i));
            lastCount = count;
            produced = count > 0;
        }
        long remaining=0;
        for(int i=0;i<fuel.tank.getTanks();i++) remaining+=fuel.tank.getFluidInTank(i).getAmount();
        fuelRemaining=remaining;
    }

    private void nativeSteps(Minecraft mc, Path target, boolean ready, MetaMachine machine) throws Exception {
        if (!northBuilt || !ready) return;
        long start = ((MeridianClock.Access)machine).enhanced$meridianClock().start();
        switch (stage) {
            case 2 -> {
                if (age < 35) return;
                require(start == MeridianClock.IDLE && fuelRemaining==0, "No fake run in empty state: clock=" + start + " fuel=" + fuelRemaining);
                server(mc, player -> {
                    require(fuel.tank.fill(GTLMaterials.StellarEnergyRocketFuel.getFluid(1_000_000),false)==1_000_000,"Rocket fuel input tank");
                    var inv=input.getInventory();
                    int slot=0;
                    for (var stack:ingredients) {
                        if (net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem()).getPath().equals("programmed_circuit")) {
                            input.getCircuitInventory().setStackInSlot(0, stack);
                            continue;
                        }
                        int left=stack.getCount();
                        while (left>0) {
                            int size=Math.min(left,stack.getMaxStackSize());
                            inv.setStackInSlot(slot++,stack.copyWithCount(size));
                            left-=size;
                        }
                    }
                });
                step();
            }
            case 3 -> {
                if (age==140 || age==400) System.out.println("MERIDIAN native waiting: server=" + serverWorking + " serverClock=" + serverClock + " clientClock=" + start + " fuel=" + fuelRemaining + " produced=" + produced);
                require(age < 460, "Native recipe did not start after input provisioning");
                if (start == MeridianClock.IDLE) return;
                require(fuelRemaining <= 900000 && fuelRemaining % 100000 == 0, "Native 100 B fuel debit step: " + fuelRemaining);
                initialClock=start;
                shot(mc,target,"08-native-working");
                server(mc, player -> serverMachine.setWorkingEnabled(false));
                step();
            }
            case 4 -> {
                if (age<20) return;
                require(start==MeridianClock.IDLE,"Working-disabled client clock must clear");
                shot(mc,target,"09-native-disabled");
                server(mc,player -> serverMachine.setWorkingEnabled(true));
                step();
            }
            case 5 -> {
                if (start==MeridianClock.IDLE) return;
                require(initialClock!=start,"New visual cycle after restart");
                step();
            }
            case 6 -> {
                if (!produced || start!=MeridianClock.IDLE) return;
                System.out.println("MERIDIAN native recipe produced actual output; fuel=" + fuelRemaining);
                Files.writeString(target.resolve("meridian.json"),"{\"status\":\"PASS\",\"scope\":\"native recipe, fuel, scheduled stop/restart, output and synced visual clock\"}");
                stage=-1;
                mc.stop();
            }
        }
    }

    private void openJei() {
        var runtime = PreviewJeiAudit.runtime;
        var manager = runtime.getRecipeManager();
        var def = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(MeridianShell.ID);
        var wrapper = manager.createRecipeLookup(MultiblockInfoCategory.RECIPE_TYPE).get()
                .filter(recipe -> recipe.definition == def).findFirst().orElseThrow();
        var widget = ((ModularWrapper<?>) wrapper).getWidget();
        if (widget instanceof LazyMultiblockPreviewWidget lazy) lazyPreview = lazy;
        else preview = (PatternPreviewWidget) widget;
        runtime.getRecipesGui().showRecipes(manager.getRecipeCategory(MultiblockInfoCategory.RECIPE_TYPE),
                java.util.List.of(wrapper), java.util.List.of());
    }

    private String frameSummary() {
        var intervals = java.util.Arrays.copyOf(frameTimes, frameCount);
        java.util.Arrays.sort(intervals);
        if (intervals.length == 0) return "no samples";
        return String.format(java.util.Locale.ROOT, "%.2f/%.2f ms, n=%d", intervals[frameCount / 2] / 1e6,
                intervals[(int) ((frameCount - 1) * .95)] / 1e6, frameCount);
    }

    private void server(Minecraft mc, java.util.function.Consumer<ServerPlayer> work) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        operation = CompletableFuture.runAsync(() -> work.accept(server.getPlayerList().getPlayer(id)), server);
    }

    private void shot(Minecraft mc, Path target, String name) throws java.io.IOException {
        camera = mc.gameRenderer.getMainCamera().getPosition().toString();
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(target.resolve(name + ".png")); }
        System.out.println("MERIDIAN " + name + " eye=" + camera + " progress=" + fixedProgress);
    }

    private boolean clientReady() throws ReflectiveOperationException {
        var field = MeridianShell.class.getDeclaredField("clientReady");
        field.setAccessible(true);
        return field.getBoolean(null);
    }

    private void step() { stage++; age = 0; }
    private static void require(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
}
