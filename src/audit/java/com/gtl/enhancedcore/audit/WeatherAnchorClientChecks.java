package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoCategory;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.client.preview.LazyMultiblockPreviewWidget;
import com.gtl.enhancedcore.common.machine.WeatherAnchorMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.WeatherAnchorShell;
import com.gtl.enhancedcore.common.world.campus.VirtualMarkerBlockEntity;
import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlotChunkGenerator;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import com.lowdragmc.lowdraglib.jei.ModularWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.data.GTLMachines;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

@Mod("enhancedcore_audit")
public final class WeatherAnchorClientChecks {
    private static final BlockPos MAIN = new BlockPos(0, 100, 0);
    private static final boolean CAMPUS_ONLY = Boolean.getBoolean("gtl.wa1.campusOnly");
    private static final boolean ACCESS_ONLY = Boolean.getBoolean("gtl.wa1.accessOnly");
    private static final boolean PREVIEWS_ONLY = Boolean.getBoolean("gtl.wa1.previewOnly");
    private static final String[] PREVIEWS = {"gtceu:create_aggregation", "gtl_enhancedcore:stellar_vortex_space_station",
            "gtl_enhancedcore:causality_terminal", "gtl_enhancedcore:infinity_singularity_compressor",
            WeatherAnchorShell.ID.toString()};
    private static final int[] CLEARANCE = {170, 81, 44, 18, 2};
    private static final int[][] STATES = {{}, {0}, {1}, {2}, {3}, {4}, {0,2}, {1,2}, {0,3}, {1,3}, {0,4}, {1,4}};
    private final List<WeatherAnchorMachine> machines = new ArrayList<>();
    private final long[][] timing = new long[2][300];
    private final int[] frames = new int[2];
    private long lastFrame;
    private int stage, state, age;
    private volatile boolean power;
    private volatile long paidTicks;
    private long lastStateDebit;
    private long fedThisTick;
    private CompletableFuture<?> operation;
    private Object preview;
    private BlockPos airCheck;
    private BlockPos campusPos;
    private WeatherAnchorMachine clientBeforeUnload;
    private AABB collision;

    public WeatherAnchorClientChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::client);
        MinecraftForge.EVENT_BUS.addListener(this::power);
        MinecraftForge.EVENT_BUS.addListener(this::frame);
    }

    private void frame(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.wa1.audit")) return;
        int phase = stage == 2 && state == 11 && age >= 20 ? 0 : stage == 5 && age >= 40 ? 1 : -1;
        long now = System.nanoTime();
        if (phase >= 0 && lastFrame != 0 && frames[phase] < timing[phase].length) timing[phase][frames[phase]++] = now - lastFrame;
        lastFrame = now;
    }

    private void client(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || stage < 0 || !Boolean.getBoolean("gtl.wa1.audit")) return;
        var mc = Minecraft.getInstance();
        var where = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        try {
            check(where.startsWith(Path.of("C:/IDEA/GTL-Enhancedcore/_work/wa1-20261214"))
                    && Files.isRegularFile(where.resolve("wa1.marker")), "Isolated fixture only");
            if (stage == 0) {
                if (mc.getOverlay() != null || mc.screen == null) return;
                mc.createWorldOpenFlows().createFreshLevel("wa1-fixture", new LevelSettings("WA-1", GameType.CREATIVE,
                        false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1214L, false, false),
                        r -> {
                            var dimensions = r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                    .value().createWorldDimensions();
                            return CAMPUS_ONLY ? dimensions.replaceOverworldGenerator(r,
                                    new PlotChunkGenerator(r.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS),
                                            PlotSettings.fileCampus("quartz_works"))) : dimensions;
                        });
                step(); return;
            }
            if (mc.player == null || mc.getOverlay() != null) return;
            if (PREVIEWS_ONLY) { verifyPreviews(mc, where); return; }
            if (operation != null) {
                if (!operation.isDone()) return;
                operation.join(); operation = null;
            }
            if (++age > 650) throw new AssertionError("Timed out stage=" + stage + ", mask-index=" + state);
            if (CAMPUS_ONLY) { verifyCampus(mc, where); return; }
            var machine = MetaMachine.getMachine(mc.level, MAIN) instanceof WeatherAnchorMachine w ? w : null;
            var volumes = DraconicVolumes.of(mc.level);
            var shell = Arrays.stream(volumes.weatherAnchors()).filter(v -> v.machine == machine).findFirst().orElse(null);
            switch (stage) {
                case 1 -> {
                    mc.options.hideGui = true;
                    onServer(mc, this::buildAll);
                    step();
                }
                case 2 -> {
                    if (ACCESS_ONLY && shell != null && shell.layout() != null && age >= 30) {
                        onServer(mc, p -> {
                            machines.get(0).setActiveRecipeType(1);
                            machines.get(0).setActiveRecipeType(4);
                            power = true;
                            aimAt(p, MAIN);
                        });
                        mc.options.hideGui = false;
                        stage = 11; age = 0;
                        return;
                    }
                    if (shell == null || shell.layout() == null || age < 40) return;
                    int mask = 0;
                    for (var bit : STATES[state]) mask |= 1 << bit;
                    if (machine.getSelectedModes() != mask || machine.isAnchoring() != (mask != 0)) return;
                    if (state == 0) check(!mc.level.noCollision(collision), "Server/client static shell parity");
                    else if (paidTicks <= lastStateDebit) return;
                    lastStateDebit = paidTicks;
                    shot(mc, where, "wa1-mask-"+mask);
                    if (state == 11) {
                        check(paidTicks > 0, "No paid anchoring ticks");
                        power = false;
                        step();
                    } else {
                        int[] before = STATES[state], after = STATES[++state];
                        onServer(mc, p -> {
                            var m = machines.get(0);
                            for (int b : before) m.setActiveRecipeType(b);
                            for (int a : after) m.setActiveRecipeType(a);
                            // Consume real energy from the installed hatches, not a synthetic client state.
                            power = true;
                        });
                        age = 0;
                    }
                }
                case 3 -> {
                    if (machine == null || machine.isAnchoring() || age < 35) return;
                    check(machine.getSelectedModes() == 18, "Power loss altered selected mode");
                    shot(mc, where, "wa1-power-off");
                    power = true;
                    step();
                }
                case 4 -> {
                    if (machine == null || !machine.isAnchoring() || age < 25) return;
                    onServer(mc, p -> {
                        var second = machines.get(1);
                        second.setActiveRecipeType(1);
                        second.setActiveRecipeType(4);
                    });
                    step();
                }
                case 5 -> {
                    if (age < 135) return;
                    check(Arrays.stream(volumes.weatherAnchors()).filter(v -> v.machine.isAnchoring()).count() >= 2,
                            "Two synchronized running anchors in the scene");
                    shot(mc, where, "wa1-multi");
                    System.out.println("WA1 frame ms median/p95 single=" + frameStats(0) + " two=" + frameStats(1));
                    operation = mc.reloadResourcePacks();
                    step();
                }
                case 6 -> {
                    if (shell == null || shell.layout() == null || !machine.isAnchoring() || age < 50) return;
                    shot(mc, where, "wa1-reload");
                    onServer(mc, p -> p.serverLevel().setBlockAndUpdate(airCheck, Blocks.STONE.defaultBlockState()));
                    step();
                }
                case 7 -> {
                    if (machine == null || machine.isFormed() || age < 25) return;
                    check(shell == null || shell.layout() == null, "Air obstruction did not remove shell");
                    check(mc.level.noCollision(collision), "Shell collision remained on invalid machine");
                    onServer(mc, p -> p.serverLevel().removeBlock(airCheck, false));
                    step();
                }
                case 8 -> {
                    if (shell == null || shell.layout() == null || !machine.isAnchoring() || age < 30) return;
                    mc.options.hideGui = false;
                    jei(WeatherAnchorShell.ID);
                    step();
                }
                case 9 -> {
                    if (!previewReady()) return;
                    var p = previewWidget();
                    var renderer = p.getPreviewControls().scene().getRenderer();
                    check(((FormedMachinePreview.SceneAccess) renderer).enhanced$modelClearance() == 2, "WA-1 preview placement clearance");
                    shot(mc, where, "wa1-jei");
                    step();
                }
                case 10 -> {
                    mc.player.closeContainer(); mc.setScreen(null);
                    onServer(mc, p -> aimAt(p, MAIN));
                    step();
                }
                case 11 -> {
                    if (age < 50 || machine == null || !machine.isAnchoring()) return;
                    shot(mc, where, "wa1-jade");
                    click(mc, MAIN);
                    step();
                }
                case 12 -> {
                    if (age < 20 || mc.screen == null) return;
                    check(mc.player.containerMenu != mc.player.inventoryMenu, "Controller menu did not open");
                    shot(mc, where, "wa1-controller-ui");
                    mc.player.closeContainer();
                    onServer(mc, p -> aimAt(p, MAIN.west(3)));
                    step();
                }
                case 13 -> {
                    if (age < 25) return;
                    click(mc, MAIN.west(3));
                    step();
                }
                case 14 -> {
                    if (age < 35) return;
                    var port = MetaMachine.getMachine(mc.level, MAIN.west(3));
                    check(port instanceof com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine
                            && mc.player.containerMenu == mc.player.inventoryMenu, "Native energy hatch has no hand-open UI");
                    shot(mc, where, "wa1-hatch-jade");
                    clientBeforeUnload = machine;
                    onServer(mc, p -> p.connection.teleport(16, 112, -720, 0, 9));
                    step();
                }
                case 15 -> {
                    if (age < 30 || mc.player.getZ() > -700 || mc.level.getChunkSource()
                            .getChunk(0, 0, net.minecraft.world.level.chunk.ChunkStatus.FULL, false) != null || machine != null) return;
                    System.out.println("WA1 client chunk actually unloaded");
                    check(Arrays.stream(volumes.weatherAnchors()).noneMatch(v -> v.machine == clientBeforeUnload), "Unloaded anchor retained in client render list");
                    onServer(mc, p -> p.connection.teleport(16, 112, -25, 0, 9));
                    step();
                }
                case 16 -> {
                    if (machine == null || shell == null || shell.layout() == null || !machine.isAnchoring() || age < 40) return;
                    check(machine != clientBeforeUnload && machine.getSelectedModes() == 18, "Chunk return did not rebuild/sync the anchor");
                    check(!mc.level.noCollision(collision), "Static shell not restored on chunk return");
                    mc.options.hideGui = true;
                    shot(mc, where, "wa1-chunk-return");
                    String scope = "controller menu, native energy hatch access, actual client chunk round trip with collision and state restored";
                    if (!ACCESS_ONLY) scope += ", all orientations, 12 paid states, power recovery, invalidation/reform, JEI and resource reload";
                    Files.writeString(where.resolve("wa1.json"), "{\"status\":\"PASS\",\"scope\":\"" + scope + "\"}");
                    stage = -1; mc.stop();
                }
            }
        } catch (Throwable ex) {
            ex.printStackTrace(); stage = -1; mc.stop();
        }
    }

    private void verifyCampus(Minecraft mc, Path where) throws Exception {
        if (stage == 1) {
            var settings = PlotSettings.fileCampus("quartz_works");
            var site = FileCampus.of("quartz_works").markers().stream()
                    .filter(m -> m.plot().id().equals(WeatherAnchorShell.ID.toString())).findFirst().orElseThrow();
            var lot = site.plot();
            campusPos = new BlockPos(lot.controllerX(), settings.surfaceY() + lot.controllerY(), lot.controllerZ());
            onServer(mc, player -> {
                var world = player.serverLevel();
                var pos = campusPos;
                world.getChunkAt(pos);
                check(world.getBlockEntity(pos) instanceof VirtualMarkerBlockEntity, "Expected new-world campus marker at " + pos);
                var def = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(WeatherAnchorShell.ID);
                var front = Direction.byName(site.frontFacing());
                player.getAbilities().flying = true; player.onUpdateAbilities();
                player.connection.teleport(pos.getX() + .5, pos.getY() + 10, pos.getZ() - 23, 0, 10);
                world.setBlockAndUpdate(pos, def.defaultBlockState());
                var m = (WeatherAnchorMachine) MetaMachine.getMachine(world, pos);
                m.setFrontFacing(front);
                var pivot = WeatherAnchorShell.placement(m);
                var envelope = WeatherAnchorShell.bounds(pivot);
                for (int x = (int)Math.floor(envelope.minX) >> 4; x <= (int)Math.floor(envelope.maxX) >> 4; x++)
                    for (int z = (int)Math.floor(envelope.minZ) >> 4; z <= (int)Math.floor(envelope.maxZ) >> 4; z++) world.getChunk(x, z);
                AdvancedBlockPattern.getAdvancedBlockPattern(m.getPattern()).autoBuild(player, m.getMultiblockState(),
                        new UltimateTerminalBehavior.AutoBuildSetting());
                part(world, BlockPos.of(pivot.pos(-3, 2, -11)), GTMachines.ENERGY_INPUT_HATCH[GTValues.ZPM], front);
                var lock = m.getPatternLock(); lock.lock();
                try {
                    check(m.checkPattern(), "WA-1 did not match at existing campus marker " + pos + ": " + m.getMultiblockState().error);
                    if (!m.isFormed()) m.onStructureFormed();
                } finally { lock.unlock(); }
                System.out.println("WA1 formed at quartz_works/works-063 " + pos + " " + front);
            });
            step();
        } else if (age >= 60 && MetaMachine.getMachine(mc.level, campusPos) instanceof WeatherAnchorMachine m && m.isFormed()) {
            check(Arrays.stream(DraconicVolumes.of(mc.level).weatherAnchors()).anyMatch(v -> v.machine == m && v.layout() != null),
                    "Campus anchor has no model/shell registration");
            shot(mc, where, "wa1-campus");
            Files.writeString(where.resolve("wa1.json"), "{\"status\":\"PASS\",\"scope\":\"quartz_works existing reservation in freshly generated isolated campus; native marker, auto-build, pattern, client model and shell\"}");
            stage = -1; mc.stop();
        }
    }

    private void verifyPreviews(Minecraft mc, Path where) throws Exception {
        age++;
        if (stage == 1) {
            if (PreviewJeiAudit.runtime == null) return;
            jei(new ResourceLocation(PREVIEWS[state]));
            step(); return;
        }
        if (age > 900) throw new AssertionError("Preview timeout: " + PREVIEWS[state] + " stage " + stage);
        if (!previewReady()) return;
        var widget = previewWidget();
        var scene = widget.getPreviewControls().scene();
        if (stage == 2) {
            int n = ((FormedMachinePreview.SceneAccess) scene.getRenderer()).enhanced$modelClearance();
            check(n == CLEARANCE[state], PREVIEWS[state] + " model clearance expected " + CLEARANCE[state] + " got " + n);
            check(!scene.getCore().isEmpty(), "Empty assembled preview " + PREVIEWS[state]);
            shot(mc, where, "preview-" + state);
            if (state == 4) {
                var click = PatternPreviewWidget.class.getDeclaredMethod("updateLayer", com.lowdragmc.lowdraglib.gui.util.ClickData.class);
                click.setAccessible(true);
                click.invoke(widget, new com.lowdragmc.lowdraglib.gui.util.ClickData());
                step(); return;
            }
        } else {
            check(!scene.getCore().isEmpty(), "Missing actual blocks in slice " + PREVIEWS[state]);
            check(scene.getCore().stream().mapToInt(BlockPos::getY).distinct().count() == 1,
                    "Slice shows multiple layers " + PREVIEWS[state]);
            shot(mc, where, "slice-" + state);
        }
        if (++state == PREVIEWS.length) {
            Files.writeString(where.resolve("wa1.json"), "{\"status\":\"PASS\",\"scope\":\"5 assembled JEI previews and actual WA-1 block-layer views\"}");
            stage = -1; mc.stop(); return;
        }
        jei(new ResourceLocation(PREVIEWS[state]));
        stage = 2; age = 0;
    }

    private void buildAll(ServerPlayer p) {
        var world = p.serverLevel();
        p.getAbilities().flying = true; p.onUpdateAbilities();
        p.connection.teleport(16, 112, -25, 0, 9);
        var def = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(WeatherAnchorShell.ID);
        Direction[] fronts = {Direction.NORTH, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST,
                Direction.EAST, Direction.SOUTH, Direction.WEST};
        var regular = GTMachines.ENERGY_INPUT_HATCH[GTValues.ZPM];
        var lasers = GTLMachines.LASER_INPUT_HATCH_16384;
        var laser = Arrays.stream(lasers).filter(d -> d != null).reduce((first, last) -> last).orElseThrow();
        for (int i = 0; i < fronts.length; i++) {
            var pos = i == 0 ? MAIN : i == 1 ? MAIN.offset(32,0,0) : MAIN.offset(60 + 52 * i,0,40);
            var front = fronts[i];
            boolean flip = i == 1 || i >= 5;
            world.setBlockAndUpdate(pos, def.defaultBlockState());
            var m = (WeatherAnchorMachine) MetaMachine.getMachine(world, pos);
            m.setFrontFacing(front); m.setFlipped(flip);
            var place = WeatherAnchorShell.placement(m);
            check(place.origin().equals(pos.below(2).relative(front.getOpposite(),11)), "Rotated bottom center");
            AdvancedBlockPattern.getAdvancedBlockPattern(m.getPattern()).autoBuild(p, m.getMultiblockState(),
                    new UltimateTerminalBehavior.AutoBuildSetting());
            for (int k : new int[]{-3,3}) part(world, BlockPos.of(place.pos(k,2,-11)), i == 1 ? null : regular, front);
            if (i == 1) part(world, BlockPos.of(place.pos(0,2,11)), laser, front.getOpposite());
            var lock = m.getPatternLock(); lock.lock();
            try {
                check(m.getFrontFacing() == front && m.isFlipped() == flip && m.checkPattern(), "WA-1 pattern: " + front + " mirror=" + flip + " " + m.getMultiblockState().error);
                if (m.isFormed()) m.onStructureInvalid();
                m.onStructureFormed();
            } finally { lock.unlock(); }
            check(m.getParts().size() == (i == 1 ? 1 : 2), "Exactly the expected bound inputs");
            check(m.getEnergyContainer().getHighestInputVoltage() >= GTValues.V[GTValues.ZPM], "Input voltage from bound hatches " + m.getEnergyContainer().getHighestInputVoltage() + ", part " + laser.getId());
            machines.add(m);
            System.out.println("WA1 formed " + front + " flip=" + flip + " center=" + place.origin() + " ports=" + m.getParts().size());
        }
        var volumes = DraconicVolumes.of(world);
        volumes.update();
        var place = WeatherAnchorShell.placement(machines.get(0));
        airCheck = BlockPos.of(place.pos(0, 28, 0));
        check(world.isEmptyBlock(airCheck), "Open upper field");
        outer: for (int y=3;y<28;y++) for (int z=-11;z<=11;z++) for (int x=-11;x<=11;x++) {
            var pos=BlockPos.of(place.pos(x,y,z));
            if (!world.isEmptyBlock(pos)) continue;
            var box=new AABB(pos).deflate(.26);
            if (!world.noCollision(box)) { collision=box; break outer; }
        }
        check(collision != null, "Native collision query did not see static shell");
        for (int x : new int[]{-3,0,3}) check(world.noCollision(new AABB(BlockPos.of(place.pos(x,2,-12))).deflate(.05)), "Service access blocked");
    }

    private static void part(Level world, BlockPos pos, MachineDefinition part, Direction front) {
        if (part == null) {
            var casing = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtceu", "high_power_casing"));
            world.setBlockAndUpdate(pos, casing.defaultBlockState());
        } else {
            world.setBlockAndUpdate(pos, part.defaultBlockState());
            MetaMachine.getMachine(world,pos).setFrontFacing(front);
        }
    }

    private void power(TickEvent.LevelTickEvent event) {
        if (!Boolean.getBoolean("gtl.wa1.audit") || machines.isEmpty() || event.level != machines.get(0).getLevel()) return;
        if (event.phase == TickEvent.Phase.START) {
            fedThisTick = 0;
            for (var m : machines) {
                var energy = m.getEnergyContainer();
                long have = energy.getEnergyStored();
                if (have > 0) energy.removeEnergy(have);
                if (power && m.isFormed() && m.getSelectedModes() != 0) {
                    long added = energy.addEnergy(WeatherAnchorMachine.ANCHOR_EUT);
                    if (m == machines.get(0)) fedThisTick = added;
                }
            }
        } else {
            var m = machines.get(0);
            long remaining = m.getEnergyContainer().getEnergyStored();
            if (fedThisTick == WeatherAnchorMachine.ANCHOR_EUT && remaining != fedThisTick) {
                check(m.isAnchoring() && remaining == 0, "Full ZPM 4A was not debited for anchoring: supplied=" + fedThisTick + " remaining=" + remaining);
                var level = (net.minecraft.server.level.ServerLevel) m.getLevel();
                int mask = m.getSelectedModes();
                if ((mask & 3) != 0) check(level.getDayTime() % 24000 == ((mask&1)!=0 ? 1000 : 13000), "Incorrect day/night anchor");
                if ((mask & 28) != 0) check(level.getLevelData().isRaining() == ((mask&24)!=0)
                        && level.getLevelData().isThundering() == ((mask&16)!=0), "Incorrect clear/rain/thunder anchor");
                paidTicks++;
            }
        }
    }

    private static void aimAt(ServerPlayer player, BlockPos target) {
        Vec3 eye = Vec3.atCenterOf(target.north(4));
        player.connection.teleport(eye.x, eye.y - player.getEyeHeight(), eye.z, 0, 0);
    }

    private static void click(Minecraft mc, BlockPos pos) {
        var ray = mc.player.pick(5, 1, false);
        check(ray instanceof BlockHitResult hit && hit.getBlockPos().equals(pos) && hit.getDirection() == Direction.NORTH,
                "North interaction obstructed at " + pos + ": " + ray);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, (BlockHitResult) ray);
    }

    private void jei(ResourceLocation id) {
        var runtime = java.util.Objects.requireNonNull(PreviewJeiAudit.runtime, "JEI runtime not available after world entry");
        var manager = runtime.getRecipeManager();
        var def = GTRegistries.MACHINES.get(id);
        var wrapper = manager.createRecipeLookup(MultiblockInfoCategory.RECIPE_TYPE).get()
                .filter(recipe -> recipe.definition == def).findFirst().orElseThrow();
        preview = ((ModularWrapper<?>) wrapper).getWidget();
        runtime.getRecipesGui().showRecipes(manager.getRecipeCategory(MultiblockInfoCategory.RECIPE_TYPE), List.of(wrapper), List.of());
    }

    private PatternPreviewWidget previewWidget() {
        return preview instanceof LazyMultiblockPreviewWidget p ? p.readyTransferWidget() : (PatternPreviewWidget) preview;
    }
    private boolean previewReady() {
        var p=previewWidget();
        return p != null && age >= 80 && !p.getPreviewControls().scene().getRenderer().isCompiling();
    }
    private void onServer(Minecraft mc, Consumer<ServerPlayer> callback) {
        var server = mc.getSingleplayerServer(); var uuid = mc.player.getUUID();
        operation = CompletableFuture.runAsync(() -> callback.accept(server.getPlayerList().getPlayer(uuid)), server);
    }
    private String frameStats(int n) {
        long[] sample=Arrays.copyOf(timing[n], frames[n]); Arrays.sort(sample);
        return sample.length == 0 ? "no samples" : "%.2f/%.2f (%d)".formatted(sample[sample.length/2]/1e6,
                sample[(int)((sample.length-1)*.95)]/1e6,sample.length);
    }
    private static void shot(Minecraft mc, Path target, String key) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(target.resolve(key + ".png")); }
        System.out.println("WA1 captured " + key);
    }
    private void step() { stage++; age = 0; }
    private static void check(boolean ok, String reason) { if (!ok) throw new AssertionError(reason); }
}
